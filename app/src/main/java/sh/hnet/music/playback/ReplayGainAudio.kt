@file:androidx.annotation.OptIn(UnstableApi::class)

package sh.hnet.music.playback

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.Decoder
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The player's renderers with ReplayGain (SPEC §11.4) applied in the audio path: every sample is
 * converted to float and scaled, so the gain changes exactly at the first sample of a track (gapless
 * included), may be positive, and hi-res sources keep their resolution (float output; Media3's own
 * audio processors would only run on a 16-bit path).
 */
class ReplayGainRenderersFactory(context: Context, private val gainSink: ReplayGainSink, private val output: AudioSink) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink = output

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        // First: ALAC and FLAC go to Music's own decoders even on phones with their own (owner's decisions 27.11.2026,
        // GH #8, and 12.12.2026, GH #2 – one decoder tested bit for bit everywhere); the track selector takes the
        // renderer with the best support, and of equals (the phone's decoder handles it too) the first
        out.add(AlacRenderer(eventHandler, eventListener, gainSink, output))
        out.add(FlacRenderer(eventHandler, eventListener, gainSink, output))
        out.add(ReplayGainRenderer(context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, gainSink, output))
    }

    companion object {
        /** The sink over Media3's own, whose outputs [bitPerfect] opens (the usual AudioTrack, or the device's own format). */
        fun sink(context: Context, bitPerfect: BitPerfectController) = ReplayGainSink(
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(true)
                .setAudioOutputProvider(BitPerfectOutputProvider.create(context, bitPerfect))
                .build(),
            bitPerfect,
        )
    }
}

/**
 * The player's sink with direct USB DAC output wired in: everything goes through [delegate] (the
 * library's RoutingAudioSink, which sends each stream's samples to the DAC or on to the fallback),
 * while the track-start call still reaches the gain sink as it does without the DAC — without this,
 * the gain's track switching (ReplayGainSink.setOutputStreamOffsetUs) would be lost on the fallback,
 * where RoutingAudioSink passes the call on nowhere.
 */
internal class UsbRoutingSink(delegate: AudioSink, private val gainSink: ReplayGainSink) : ForwardingAudioSink(delegate) {
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) = gainSink.setOutputStreamOffsetUs(outputStreamOffsetUs)
}

/**
 * Media3's renderer over the phone's decoders, telling the sink which track each stream is
 * (ReplayGainSink.noteStream) as the decoder starts reading it.
 */
private class ReplayGainRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    selector: MediaCodecSelector,
    fallback: Boolean,
    handler: Handler,
    listener: AudioRendererEventListener,
    private val gainSink: ReplayGainSink,
    output: AudioSink,
) : MediaCodecAudioRenderer(context, codecAdapterFactory, selector, fallback, handler, listener, output) {
    // FLAC is never the phone's: a file Music's decoder refuses (no or a damaged STREAMINFO) would go back to Samsung's
    // decoder and its noise (GH #2); with no renderer taking it the player skips it and says so (PlaybackProblems)
    override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_FLAC) RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        else super.supportsFormat(mediaCodecSelector, format)

    override fun onStreamChanged(formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId) {
        // Before super: the first stream's output starts inside it
        gainSink.noteStream(this, offsetUs, trackGain(timeline, mediaPeriodId))
        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
    }

    override fun onDisabled() {
        gainSink.forgetStreams(this)
        super.onDisabled()
    }
}

/**
 * A renderer over one of Music's own decoders (ALAC, FLAC), telling the sink which track each stream is, as
 * ReplayGainRenderer does for the phone's decoders.
 */
internal abstract class OwnDecoderRenderer<T : Decoder<DecoderInputBuffer, out SimpleDecoderOutputBuffer, out DecoderException>>(
    handler: Handler?,
    listener: AudioRendererEventListener?,
    output: AudioSink,
    private val gainSink: ReplayGainSink,
) : DecoderAudioRenderer<T>(handler, listener, output) {
    override fun onStreamChanged(formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId) {
        // Before super: the first stream's output starts inside it
        gainSink.noteStream(this, offsetUs, trackGain(timeline, mediaPeriodId))
        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
    }

    override fun onDisabled() {
        gainSink.forgetStreams(this)
        super.onDisabled()
    }
}

/** What decides the gain of the queue item [id] plays: its tags and whether its album plays in order. */
internal fun trackGain(timeline: Timeline, id: MediaSource.MediaPeriodId): TrackGain? {
    if (timeline.getIndexOfPeriod(id.periodUid) == C.INDEX_UNSET) return null
    val windowIndex = timeline.getPeriodByUid(id.periodUid, Timeline.Period()).windowIndex
    fun item(index: Int): MediaItem? = if (index in 0 until timeline.windowCount) timeline.getWindow(index, Timeline.Window()).mediaItem else null
    val current = item(windowIndex) ?: return null
    // Neighbors in queue order; with shuffle on the album never counts as playing in order
    val inOrder = albumInOrder(false, { i -> item(i)?.albumKey }, windowIndex, timeline.windowCount)
    return TrackGain(current.gainTags(), inOrder)
}

/** What decides a track's gain besides the settings. */
data class TrackGain(val tags: GainTags, val albumInOrder: Boolean)

/**
 * Converts PCM to float and applies the current track's gain, then the equalizer, on the way into
 * the real sink. Input buffers are consumed through a converted copy, kept until the real sink has
 * taken all of it. A stream that goes out bit-perfect is converted only (exactly, for 16- and
 * 24-bit sources): neither the gain nor the equalizer touches it.
 */
class ReplayGainSink(sink: AudioSink, private val bitPerfect: BitPerfectController? = null) : ForwardingAudioSink(sink) {
    @Volatile var settings = GainSettings()
        set(value) { field = value; update() }

    @Volatile var shuffle = false
        set(value) { field = value; update() }

    /** What the equalizer applies, or null while it is off (SPEC-equalizer §11.1: after ReplayGain). */
    @Volatile var equalizer: EqSettings? = null

    private val eq = EqProcessor()
    private var channels = 0

    @Volatile private var track: TrackGain? = null
    @Volatile private var gain = 1f

    private var encoding = C.ENCODING_INVALID
    private var converted: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var source: ByteBuffer? = null
    private var sourceTimeUs = C.TIME_UNSET
    private var sourceStart = 0
    /** A buffer handed on unconverted that the real sink hasn't finished yet. */
    private var passing = false
    /** The stream goes out bit-perfect: nothing changes its samples. */
    private var exact = false
    private var sampleRate = 0
    /** Halved to a rate the device takes (96 kHz to 48 kHz): resampled before the output. */
    private var decimator: Decimator? = null
    private var decimated: ByteBuffer = ByteBuffer.allocateDirect(0)
    /** A decimated buffer the real sink hasn't taken whole yet. */
    private var pendingDecimated: ByteBuffer? = null
    private var pendingPt = C.TIME_UNSET
    private var pendingCount = 0

    /**
     * Which track each stream is, by its offset: noted by a renderer as its decoder starts reading the stream, taken
     * when the stream's first sample reaches the output (the decoder reads ahead, so the two moments differ by
     * everything still buffered). Every audio renderer (the phone's decoders, Music's ALAC and FLAC) shares this sink.
     * Playback thread only.
     */
    private val streams = HashMap<Long, Pair<Any, TrackGain?>>()

    fun noteStream(renderer: Any, offsetUs: Long, gain: TrackGain?) {
        streams[offsetUs] = renderer to gain
    }

    /** A renderer disabled: its streams won't be output. */
    fun forgetStreams(renderer: Any) {
        streams.values.removeAll { it.first === renderer }
    }

    /**
     * Every renderer says here when output moves to its next stream. Media3 1.11 never passes TIME_UNSET (no stream);
     * should it, the gain stays: every stream's start sets its own.
     */
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        if (outputStreamOffsetUs == C.TIME_UNSET) return
        startTrack(streams.remove(outputStreamOffsetUs)?.second)
    }

    /** The gain of the track whose samples come next. Playback thread. */
    fun startTrack(next: TrackGain?) {
        track = next
        update()
    }

    private fun update() {
        val current = track
        gain = if (current == null) 1f else ReplayGain.compute(current.tags, settings, current.albumInOrder && !shuffle)?.linear ?: 1f
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        val format = audioSinkConfig.format
        encoding = if (format.pcmEncoding in CONVERTIBLE) format.pcmEncoding else C.ENCODING_INVALID
        channels = format.channelCount
        sampleRate = format.sampleRate
        if (encoding != C.ENCODING_INVALID) eq.configure(format.sampleRate, channels)
        // Decided here, per stream; the output is opened to match when this stream's first sample is due
        exact = bitPerfect?.prepare(format.sampleRate, exactBits(encoding), channels) == true
        val target = if (exact) format.sampleRate else bitPerfect?.fallbackRate ?: 0
        decimator = if (target > 0 && target != format.sampleRate && encoding != C.ENCODING_INVALID && format.sampleRate % target == 0)
            Decimator(channels, format.sampleRate / target, format.sampleRate) else null
        if (encoding == C.ENCODING_INVALID) {
            super.configure(audioSinkConfig)
        } else {
            val asFloat = format.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .setSampleRate(if (decimator != null) target else format.sampleRate).build()
            super.configure(
                AudioSink.AudioSinkConfig.Builder(asFloat)
                    .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                    .setTimeline(audioSinkConfig.timeline)
                    .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                    .build(),
            )
        }
        clearPending()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (decimator != null) return handleDecimated(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (encoding == C.ENCODING_INVALID) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        eq.set(if (exact) null else equalizer)
        val applied = if (exact) 1f else gain
        // Already float and nothing to do (ReplayGain off or 0 dB, equalizer off): passed on as it is, no
        // copy. A buffer the real sink has begun stays its own until it has taken all of it: the sink
        // refuses another buffer in its place, so the equalizer switched on meanwhile starts with the next
        if (passing || (encoding == C.ENCODING_PCM_FLOAT && applied == 1f && (exact || eq.idle) && source == null)) {
            val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            passing = !done
            return done
        }
        val inBytes = bytesPerSample(encoding)
        // The same buffer comes back until it's consumed; a new one (or the same object reused by
        // the codec for the next output) is converted once
        if (buffer !== source || presentationTimeUs != sourceTimeUs || !converted.hasRemaining()) {
            convert(buffer, inBytes, applied)
            source = buffer
            sourceTimeUs = presentationTimeUs
            sourceStart = buffer.position()
        }
        val done = super.handleBuffer(converted, presentationTimeUs, encodedAccessUnitCount)
        // Mirror what the real sink took, in the input's sample size
        buffer.position(sourceStart + converted.position() / 4 * inBytes)
        if (done) clearPending()
        return done
    }

    /** Halved to a rate the device takes: converted, then decimated whole buffers at a time. */
    private fun handleDecimated(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val pending = pendingDecimated
        if (pending != null) {
            if (!super.handleBuffer(pending, pendingPt, pendingCount)) return false
            pendingDecimated = null
        }
        val sink = decimator ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val inBytes = bytesPerSample(encoding)
        val applied = if (exact) 1f else gain
        source = buffer
        sourceTimeUs = presentationTimeUs
        sourceStart = buffer.position()
        convert(buffer, inBytes, applied)
        val inputFrames = converted.remaining() / 4 / channels
        val capacity = sink.maxOutputFrames(inputFrames) * channels * 4
        if (decimated.capacity() < capacity) decimated = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
        decimated.clear()
        sink.decimate(converted, decimated)
        decimated.flip()
        if (!decimated.hasRemaining()) {
            // Still filling the filter window: the input is taken, nothing goes out yet
            clearPending()
            return true
        }
        if (!super.handleBuffer(decimated, presentationTimeUs, encodedAccessUnitCount)) {
            pendingDecimated = decimated
            pendingPt = presentationTimeUs
            pendingCount = encodedAccessUnitCount
            return false
        }
        clearPending()
        return true
    }

    private fun convert(input: ByteBuffer, inBytes: Int, g: Float) {
        val samples = input.remaining() / inBytes
        if (converted.capacity() < samples * 4) converted = ByteBuffer.allocateDirect(samples * 4).order(ByteOrder.nativeOrder())
        converted.clear()
        converted.order(ByteOrder.nativeOrder())
        val src = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> repeat(samples) { converted.putFloat(src.getFloat() * g) }
            C.ENCODING_PCM_16BIT -> repeat(samples) { converted.putFloat(src.getShort() / 32768f * g) }
            // DSD prepared as DoP while bit-perfect output was possible, and it no longer is: as PCM it
            // would be noise, so silence until the player has opened the file again (as PCM)
            C.ENCODING_PCM_24BIT if !exact && sampleRate >= DOP_MIN_RATE && channels > 0 && BitPerfect.isDop24(input, channels) ->
                repeat(samples) { converted.putFloat(0f) }
            C.ENCODING_PCM_24BIT -> repeat(samples) {
                val v = (src.get().toInt() and 0xFF) or ((src.get().toInt() and 0xFF) shl 8) or (src.get().toInt() shl 16)
                converted.putFloat(v / 8388608f * g)
            }
            C.ENCODING_PCM_32BIT -> repeat(samples) { converted.putFloat((src.getInt() / 2147483648.0).toFloat() * g) }
        }
        converted.flip()
        // The equalizer over the converted samples, channel by channel as they are interleaved
        if (!exact && !eq.idle && channels > 0) {
            var channel = 0
            var at = 0
            repeat(samples) {
                converted.putFloat(at, eq.process(channel, converted.getFloat(at)))
                at += 4
                if (++channel == channels) channel = 0
            }
        }
    }

    private fun clearPending() {
        passing = false
        source = null
        sourceTimeUs = C.TIME_UNSET
        pendingDecimated = null
        converted.clear().limit(0)
    }

    override fun flush() {
        clearPending()
        decimator?.reset()
        eq.reset()
        super.flush()
    }

    override fun reset() {
        clearPending()
        decimator?.reset()
        super.reset()
    }

    private companion object {
        /** DSD64 as DoP; nothing slower can be DoP. */
        const val DOP_MIN_RATE = 176_400
        val CONVERTIBLE = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)

        /** The size of integer samples the float path carries exactly; 0 for the rest (32-bit, float, not PCM). */
        fun exactBits(encoding: Int) = when (encoding) {
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT -> 24
            else -> 0
        }

        fun bytesPerSample(encoding: Int) = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
    }
}
