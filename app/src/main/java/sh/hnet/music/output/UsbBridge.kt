package sh.hnet.music.output

import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.ostrichbat2k.usbdac.UsbDacPreferences
import org.ostrichbat2k.usbdac.UsbDacPreferences.Listener
import sh.hnet.music.playback.OutputKind
import sh.hnet.music.playback.OutputSnapshot

/**
 * The library's settings over Music's own (libusbdac): direct USB DAC output is on while a connected
 * USB device is remembered bit-perfect — the output screen's switch — and the library's two switches
 * (enabled, bitPerfectMode) follow it together, since Music has the one switch. A change is told to
 * the library's listeners (the manager activates or releases the DAC there).
 */
class UsbBridge(
    private val devices: StateFlow<DevicesState>,
    private val system: StateFlow<OutputSnapshot>,
    scope: CoroutineScope,
) : UsbDacPreferences {
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile private var on = false

    init {
        scope.launch { devices.collect { changed() } }
        scope.launch { system.collect { changed() } }
    }

    private fun changed() {
        val now = derive()
        if (now == on) return
        on = now
        listeners.forEach { it.onUsbEnabledChanged(); it.onBitPerfectModeChanged() }
    }

    /** A connected USB device is remembered bit-perfect: direct output is on. */
    private fun derive(): Boolean {
        val connected = system.value.connected.filter { it.kind == OutputKind.USB }.mapTo(HashSet()) { it.key }
        return devices.value.bitPerfectKeys.any { it in connected }
    }

    override val enabled: Boolean get() = on
    override val bitPerfectMode: Boolean get() = on
    override var volumeDb: Int? = null
    override val abxTestMode: Boolean get() = false
    override val volumeStepPercent: Int get() = UsbDacPreferences.MAX_VOLUME_STEP_PERCENT
    override val maxVolumePercent: Int get() = UsbDacPreferences.DEFAULT_MAX_VOLUME_PERCENT
    override val manualReleaseControl: Boolean get() = false

    override fun registerListener(listener: Listener) { listeners.add(listener) }

    override fun unregisterListener(listener: Listener) { listeners.remove(listener) }
}