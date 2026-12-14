@file:androidx.annotation.OptIn(UnstableApi::class)

package sh.hnet.music.playback

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink

/**
 * FLAC through Music's own decoder ([FlacDecoder]) as a Media3 renderer, into the same ReplayGainSink as the others:
 * integer PCM out (16, packed 24 or 32 bits), so the phone's decoder is never asked for float (GH #2). Between FLAC
 * and another format the renderer changes, so that join isn't gapless.
 */
internal class FlacRenderer(
    handler: Handler?,
    listener: AudioRendererEventListener?,
    gainSink: ReplayGainSink,
    output: AudioSink,
) : OwnDecoderRenderer<FlacMediaDecoder>(handler, listener, output, gainSink) {
    override fun getName() = "FlacRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_FLAC) return C.FORMAT_UNSUPPORTED_TYPE
        val info = format.flacInfo() ?: return C.FORMAT_UNSUPPORTED_SUBTYPE
        return if (sinkSupportsFormat(info.pcmFormat())) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): FlacMediaDecoder {
        val info = format.flacInfo() ?: throw FlacDecoderException("No STREAMINFO")
        return FlacMediaDecoder(info, format.maxInputSize)
    }

    override fun getOutputFormat(decoder: FlacMediaDecoder): Format = decoder.info.pcmFormat()
}

private fun Format.flacInfo(): FlacStreamInfo? = initializationData.firstOrNull()?.let {
    try {
        FlacStreamInfo.parse(it)
    } catch (_: FlacException) {
        null
    }
}

private fun FlacStreamInfo.pcmFormat(): Format {
    val encoding = when (outputBytes) {
        2 -> C.ENCODING_PCM_16BIT
        3 -> C.ENCODING_PCM_24BIT
        else -> C.ENCODING_PCM_32BIT
    }
    return Util.getPcmFormat(encoding, channels, sampleRate)
}

/** One FLAC frame per input buffer, as Media3's extractors (FLAC, MP4, Ogg, Matroska) hand them on; frames don't depend on each other. */
internal class FlacMediaDecoder(val info: FlacStreamInfo, maxInputSize: Int) :
    SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, FlacDecoderException>(
        // Only the arrays' sizes count: SimpleDecoder fills them with createInputBuffer and createOutputBuffer
        Array(BUFFERS) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED) },
        Array(BUFFERS) { SimpleDecoderOutputBuffer {} },
    ) {
    private val flac = FlacDecoder(info)
    private var silence = ByteArray(0)
    private var damagedInARow = 0

    init {
        // A verbatim frame of the largest block is the most an encoder writes; a little over it for the headers. At most
        // 256 kB to begin with (16 buffers of it, and a hostile STREAMINFO may claim 16 MB): a buffer grows for a larger frame
        val verbatim = info.maxBlockSize * info.channels * (info.bitsPerSample + 1) / 8 + INPUT_SLACK
        setInitialInputBufferSize(minOf(if (maxInputSize != Format.NO_VALUE) maxInputSize else verbatim, MAX_INITIAL_INPUT))
    }

    override fun getName() = "sh.hnet.music.flac"

    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)

    override fun createOutputBuffer() = SimpleDecoderOutputBuffer(::releaseOutputBuffer)

    override fun createUnexpectedDecodeException(error: Throwable) = FlacDecoderException("Unexpected decode error", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): FlacDecoderException? {
        // After a flush (a seek) earlier damage doesn't count
        if (reset) damagedInARow = 0
        val input = inputBuffer.data ?: return FlacDecoderException("No input")
        try {
            val n = flac.decode(input.array(), input.arrayOffset() + input.position(), input.remaining())
            val output = outputBuffer.init(inputBuffer.timeUs, flac.outputSize(n))
            flac.write(output, n)
            output.flip()
            damagedInARow = 0
        } catch (e: FlacException) {
            // One damaged frame plays as silence (as libFLAC does with a CRC error), as long as its header says, else
            // a block of the stream; a file that keeps failing is an error (the player skips it and says the file is
            // damaged), not a track of silence
            if (++damagedInARow > MAX_DAMAGED_IN_A_ROW) return FlacDecoderException("Damaged FLAC frames", e)
            val size = flac.outputSize(flac.headerBlockSize.takeIf { it > 0 } ?: info.maxBlockSize)
            if (silence.size < size) silence = ByteArray(size)
            val output = outputBuffer.init(inputBuffer.timeUs, size)
            output.put(silence, 0, size)
            output.flip()
        }
        return null
    }

    private companion object {
        const val BUFFERS = 16
        const val INPUT_SLACK = 1024
        /** 16 of them up front: enough for usual frames (a few tens of kB); a larger one grows its buffer. */
        const val MAX_INITIAL_INPUT = 256 * 1024

        /** About 0.8 s at 44.1 kHz in blocks of 4096. */
        const val MAX_DAMAGED_IN_A_ROW = 8
    }
}

internal class FlacDecoderException(message: String, cause: Throwable? = null) : DecoderException(message, cause)
