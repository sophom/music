package sh.hnet.music.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

class DecimatorTest {
    private fun run(channels: Int, ratio: Int, inputRate: Int, frames: Int, sample: (frame: Int, channel: Int) -> Float): FloatArray {
        val decimator = Decimator(channels, ratio, inputRate)
        val input = ByteBuffer.allocate(frames * channels * 4).order(ByteOrder.nativeOrder())
        for (f in 0 until frames) for (c in 0 until channels) input.putFloat(sample(f, c))
        input.flip()
        val out = ByteBuffer.allocate(decimator.maxOutputFrames(frames) * channels * 4).order(ByteOrder.nativeOrder())
        decimator.decimate(input, out)
        out.flip()
        return FloatArray(out.remaining() / 4) { out.getFloat() }
    }

    @Test
    fun silenceStaysSilent() {
        val out = run(2, 2, 96_000, 10_000) { _, _ -> 0f }
        assertTrue(out.isNotEmpty())
        assertTrue(out.all { it == 0f })
    }

    @Test
    fun aConstantComesThroughWhole() {
        val out = run(2, 2, 96_000, 20_000) { _, _ -> 0.5f }
        // Away from the window's edges the steady state holds the level
        assertTrue(out.drop(4_000).dropLast(4_000).all { abs(it - 0.5f) < 1e-4f })
    }

    @Test
    fun aToneKeepsItsLevel() {
        val out = run(2, 2, 96_000, 96_000) { f, _ -> 0.5f * sin(2 * PI * 1_000 * f / 96_000.0).toFloat() }
        // RMS over the middle: a sine of amplitude 0.5 has RMS 0.5 / sqrt(2)
        val middle = out.drop(4_000).dropLast(4_000)
        val rms = sqrt(middle.sumOf { it * it.toDouble() } / middle.size)
        assertTrue("rms=$rms", abs(rms - 0.5 / sqrt(2.0)) < 0.01)
    }

    @Test
    fun aboveTheOutputNyquistIsCut() {
        // 30 kHz at 96 kHz would fold to 18 kHz at 48 kHz if the filter let it through
        val out = run(1, 2, 96_000, 96_000) { f, _ -> 0.5f * sin(2 * PI * 30_000 * f / 96_000.0).toFloat() }
        val middle = out.drop(4_000).dropLast(4_000)
        val rms = sqrt(middle.sumOf { it * it.toDouble() } / middle.size)
        assertTrue("rms=$rms", rms < 0.01)
    }

    @Test
    fun theCountHalvesOnceTheWindowFills() {
        // The first outputs wait for half the window of input; after that one per two frames
        val out = run(1, 2, 96_000, 10_000) { _, _ -> 0f }
        assertTrue("count=${out.size}", out.size in 1_900..5_000)
    }
}
