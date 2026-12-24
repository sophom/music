package sh.hnet.music.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import org.ostrichbat2k.usbdac.protocol.UsbDeviceCapabilities
import org.ostrichbat2k.usbdac.streaming.IsoPacing
import org.ostrichbat2k.usbdac.streaming.IsoPacketBudget

/** One way a device's mixer can be set up, as the system reports it. [bits] 0: an encoding we don't name. */
data class OutputFormat(val sampleRate: Int, val bits: Int, val float: Boolean, val channels: Int)

/** The formats sharing a sample size and channel count, with every rate they come in, ascending. */
data class OutputFormatGroup(val bits: Int, val float: Boolean, val channels: Int, val sampleRates: List<Int>)

object OutputDevices {
    /** [formats] by sample size and channels (widest first), each with its rates in ascending order. */
    fun grouped(formats: List<OutputFormat>): List<OutputFormatGroup> =
        formats.groupBy { Triple(it.bits, it.float, it.channels) }
            .map { (key, list) -> OutputFormatGroup(key.first, key.second, key.third, list.map { it.sampleRate }.distinct().sorted()) }
            .sortedWith(compareBy<OutputFormatGroup> { it.channels }.thenBy { it.bits }.thenBy { it.float })

    /** The first connected USB audio output. */
    fun usbDevice(audio: AudioManager): AudioDeviceInfo? = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in USB_TYPES }

    /**
     * The rates one descriptor format takes: UAC 1.0 declares them on the format, UAC 2/3 on the
     * clock source, whose discrete ranges (min == max) are the exact rates it supports. Empty
     * when the device declared neither readably.
     */
    fun rates(capabilities: UsbDeviceCapabilities, format: org.ostrichbat2k.usbdac.protocol.UacStreamFormat): List<Int> =
        format.sampleRates.ifEmpty {
            capabilities.clockSupportedRates.mapNotNull { (min, max) -> min.takeIf { it == max } }
        }

    /** Every rate the device's descriptors report, whatever the sample size; null when none is known. */
    fun supportedRates(capabilities: UsbDeviceCapabilities?): Set<Int>? =
        capabilities?.topology?.formats?.flatMap { rates(capabilities, it) }?.toSet()?.takeIf { it.isNotEmpty() }

    /** The descriptor formats as [OutputFormat]s, for the same grouping and showing as the HAL ones. */
    fun formats(capabilities: UsbDeviceCapabilities): List<OutputFormat> {
        val channels = capabilities.topology.channelCount.takeIf { it > 0 } ?: 2
        return capabilities.topology.formats.flatMap { format ->
            rates(capabilities, format).map { OutputFormat(it, format.bitResolution, false, channels) }
        }.distinct()
    }

    /** The bit-perfect rates the system reports for [key] (HAL only); null when it reports none. */
    fun supportedRates(snapshot: OutputSnapshot, key: String?): Set<Int>? =
        key?.let { snapshot.bitPerfectFormats[it] }?.map { it.sampleRate }?.toSet()?.takeIf { it.isNotEmpty() }

    /**
     * The rates to pick a DSD conversion from: the descriptors when a direct session is up, else
     * the system's. Descriptor rates are further filtered by packet budget -- a clock may declare
     * 88.2 kHz while no streaming endpoint can carry it at the device's pacing, and converting
     * there stalls the stream instead of playing.
     */
    fun dsdSupportedRates(capabilities: UsbDeviceCapabilities?, snapshot: OutputSnapshot, key: String?): Set<Int>? {
        val caps = capabilities ?: return supportedRates(snapshot, key)
        val rates = supportedRates(caps) ?: return supportedRates(snapshot, key)
        val channels = caps.topology.channelCount.takeIf { it > 0 } ?: 2
        return caps.topology.formats.flatMap { format ->
            val packetsPerSecond =
                IsoPacing.forSpeedOrInferred(0, format.maxPacketSize, 8, format.bInterval).packetsPerSecond
            rates.filter { IsoPacketBudget.rejectionReason(format, it, channels, packetsPerSecond) == null }
        }.toSet()
    }

    /** [format] as we compare and show it. */
    fun format(format: AudioFormat): OutputFormat {
        val (bits, float) = when (format.encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 8 to false
            AudioFormat.ENCODING_PCM_16BIT -> 16 to false
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24 to false
            AudioFormat.ENCODING_PCM_32BIT -> 32 to false
            AudioFormat.ENCODING_PCM_FLOAT -> 32 to true
            else -> 0 to false
        }
        return OutputFormat(format.sampleRate, bits, float, format.channelCount)
    }

    private val USB_TYPES = setOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY)
}
