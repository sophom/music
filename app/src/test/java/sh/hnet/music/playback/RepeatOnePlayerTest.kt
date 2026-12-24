package sh.hnet.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class RepeatOnePlayerTest {
    /** What Play does to a player paused (or [playing]) at [position] of a track of 3 minutes. */
    private fun play(position: Long, hasNext: Boolean = false, duration: Long = 180_000, playing: Boolean = false): List<String> {
        val calls = mutableListOf<String>()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "getCurrentPosition" -> position
                "getDuration" -> duration
                "hasNextMediaItem" -> hasNext
                "getPlayWhenReady" -> playing
                "play", "seekToDefaultPosition" -> { calls += method.name; null }
                else -> error(method.name)
            }
        } as Player
        RepeatOnePlayer(player).play()
        return calls
    }

    @Test
    fun `the last track paused at its end starts again`() {
        // As Media3 leaves a seek to the end, and really at it
        assertEquals(listOf("seekToDefaultPosition", "play"), play(179_999))
        assertEquals(listOf("seekToDefaultPosition", "play"), play(180_000))
    }

    @Test
    fun `anything else plays on from where it is`() {
        assertEquals(listOf("play"), play(170_000))
        assertEquals(listOf("play"), play(179_999, hasNext = true))
        assertEquals(listOf("play"), play(179_999, playing = true))
        assertEquals(listOf("play"), play(0, duration = C.TIME_UNSET))
    }
}
