package sh.hnet.music.playback

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Float PCM downsampled by an integer [ratio] (96 kHz to 48 kHz), through a linear-phase
 * Kaiser-windowed FIR: the aliasing band above the output's Nyquist is cut before dropping,
 * so a rate the device doesn't take still plays – resampled, not bit-perfect.
 *
 * Output frame [n] is centered on input frame [n] × [ratio], needing half a window of input
 * beyond it: fed by the next call, or dropped with the tail at [reset]. Not thread-safe;
 * one instance per stream. Buffers are native-order floats, interleaved by channel.
 */
class Decimator(private val channels: Int, val ratio: Int, inputRate: Int) {
    private val taps: DoubleArray
    private val delay: Int

    private val history = ArrayDeque<FloatArray>()
    private var base = 0L
    private var seen = 0L
    private var nextOut = 0L

    init {
        require(channels > 0 && ratio >= 2) { "Decimator needs channels and an integer ratio >= 2" }
        taps = lowPass(inputRate, inputRate / ratio)
        delay = (taps.size - 1) / 2
    }

    /** Back to silence, for a seek: the next input is taken as the start of a stream. */
    fun reset() {
        history.clear()
        base = 0
        seen = 0
        nextOut = 0
    }

    /** The output frames the input can add, at most: one per [ratio] input frames. */
    fun maxOutputFrames(inputFrames: Int) = inputFrames / ratio + 1

    /** [input]'s float frames decimated into [out], which must hold [maxOutputFrames] frames. */
    fun decimate(input: ByteBuffer, out: ByteBuffer) {
        val frame = FloatArray(channels)
        while (input.remaining() >= channels * 4) {
            for (c in 0 until channels) frame[c] = input.getFloat()
            history.addLast(frame.copyOf())
            seen++
            while (seen - 1 >= 2 * nextOut + delay) {
                val windowStart = 2 * nextOut - delay
                for (c in 0 until channels) {
                    var sum = 0.0
                    for (k in taps.indices) {
                        // Before the stream starts the input counts as silence
                        val absIdx = windowStart + k
                        if (absIdx >= 0) sum += taps[k] * history[(absIdx - base).toInt()][c]
                    }
                    out.putFloat(sum.toFloat())
                }
                nextOut++
                while (base < 2 * nextOut - delay && history.isNotEmpty()) {
                    history.removeFirst()
                    base++
                }
            }
        }
    }

    companion object {
        private const val STOPBAND_DB = 60.0

        /** The anti-aliasing filter: flat to 45 % of the output rate, down at its Nyquist. */
        internal fun lowPass(inputRate: Int, outputRate: Int): DoubleArray {
            val pass = outputRate * 0.45
            val stop = outputRate / 2.0
            val width = 2 * PI * (stop - pass) / inputRate
            var count = (ceil((STOPBAND_DB - 7.95) / (2.285 * width) / 16).toInt() + 1) * 16
            if (count % 2 == 0) count++
            val beta = 0.1102 * (STOPBAND_DB - 8.7)
            val cutoff = (pass + stop) / 2 / inputRate
            val center = (count - 1) / 2.0
            val taps = DoubleArray(count) { n ->
                val m = n - center
                val sinc = if (m == 0.0) 2 * cutoff else sin(2 * PI * cutoff * m) / (PI * m)
                val r = m / center
                sinc * bessel0(beta * sqrt((1 - r * r).coerceAtLeast(0.0))) / bessel0(beta)
            }
            val sum = taps.sum()
            for (n in taps.indices) taps[n] /= sum
            return taps
        }

        /** The modified Bessel function of the first kind, order 0 (for the Kaiser window). */
        private fun bessel0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            var k = 1
            while (term > sum * 1e-17) {
                term *= (x / (2 * k)) * (x / (2 * k))
                sum += term
                k++
            }
            return sum
        }
    }
}
