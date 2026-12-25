package sh.hnet.music.output

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.ostrichbat2k.usbdac.UsbDacPreferences
import sh.hnet.music.playback.AudioOutput
import sh.hnet.music.playback.OutputKind
import sh.hnet.music.playback.OutputSnapshot

class UsbBridgeTest {
    private val devices = MutableStateFlow(DevicesState())
    private val system = MutableStateFlow(OutputSnapshot())
    // Unconfined: the bridge's collectors run as the flows change, on this thread
    private val bridge = UsbBridge(devices, system, scope = CoroutineScope(Dispatchers.Unconfined))

    private val cobalt = AudioOutput(OutputKind.USB, "DragonFly Cobalt")
    private val changes = mutableListOf<String>()
    private val listener = object : UsbDacPreferences.Listener {
        override fun onUsbEnabledChanged() { changes.add("enabled") }
    }

    @Test
    fun maxVolumePercentDefaultsWithoutPreferences() {
        assertEquals(UsbDacPreferences.DEFAULT_MAX_VOLUME_PERCENT, bridge.maxVolumePercent)
    }

    @Test
    fun connectedAndRememberedBitPerfectTurnsOn() {
        bridge.registerListener(listener)
        system.value = OutputSnapshot(connected = listOf(cobalt))
        devices.value = devices.value.withBitPerfect(cobalt, on = true)
        assertTrue(bridge.enabled)
        assertTrue(bridge.bitPerfectMode)
        assertEquals(listOf("enabled"), changes)
    }

    @Test
    fun rememberedButNotConnectedStaysOff() {
        devices.value = devices.value.withBitPerfect(cobalt, on = true)
        assertFalse(bridge.enabled)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun connectedButNotRememberedStaysOff() {
        system.value = OutputSnapshot(connected = listOf(cobalt))
        assertFalse(bridge.enabled)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun switchOffTurnsOffAndTells() {
        system.value = OutputSnapshot(connected = listOf(cobalt))
        devices.value = devices.value.withBitPerfect(cobalt, on = true)
        bridge.registerListener(listener)
        devices.value = devices.value.withBitPerfect(cobalt, on = false)
        assertFalse(bridge.enabled)
        assertEquals(listOf("enabled"), changes)
    }
}