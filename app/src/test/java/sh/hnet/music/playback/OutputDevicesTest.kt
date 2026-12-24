package sh.hnet.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import org.ostrichbat2k.usbdac.protocol.SyncType
import org.ostrichbat2k.usbdac.protocol.UacPlaybackTopology
import org.ostrichbat2k.usbdac.protocol.UacStreamFormat
import org.ostrichbat2k.usbdac.protocol.UsbDeviceCapabilities

class OutputDevicesTest {
    @Test
    fun `formats are grouped by sample size and channels, rates ascending and once each`() {
        val formats = listOf(
            OutputFormat(96_000, 24, false, 2), OutputFormat(44_100, 24, false, 2), OutputFormat(44_100, 16, false, 2),
            OutputFormat(96_000, 24, false, 2), OutputFormat(48_000, 32, true, 2), OutputFormat(48_000, 32, false, 2), OutputFormat(48_000, 16, false, 1),
        )
        assertEquals(
            listOf(
                OutputFormatGroup(16, false, 1, listOf(48_000)),
                OutputFormatGroup(16, false, 2, listOf(44_100)),
                OutputFormatGroup(24, false, 2, listOf(44_100, 96_000)),
                OutputFormatGroup(32, false, 2, listOf(48_000)),
                OutputFormatGroup(32, true, 2, listOf(48_000)),
            ),
            OutputDevices.grouped(formats),
        )
        assertEquals(emptyList<OutputFormatGroup>(), OutputDevices.grouped(emptyList()))
    }

    @Test
    fun `dsd rates keep only rates a streaming endpoint can carry at inferred pacing`() {
        // XMOS HIFI DSD shape: clock declares 88.2 kHz, one 24-bit alt-setting with a
        // 392-byte endpoint. At inferred microframe pacing 88.2 kHz fits; a 64-byte
        // full-speed endpoint would not.
        val capabilities = UsbDeviceCapabilities(
            deviceName = "HIFI DSD", vendorId = 8369, productId = 8,
            topology = UacPlaybackTopology(
                configurationValue = 1, controlInterfaceNumber = 0, streamingInterfaceNumber = 1,
                uacVersion = 2, clockSourceId = 41, outputFeatureUnitId = -1, mixerUnitId = -1,
                mixerInputChannelBase = -1, powerDomainId = -1, powerDomainD1RecoveryUs = 0,
                powerDomainD2RecoveryUs = 0, channelCount = 2,
                formats = listOf(
                    UacStreamFormat(
                        alternateSetting = 1, bitResolution = 24, subslotSize = 3,
                        clusterDescriptorId = -1, endpointAddress = 0x01, maxPacketSize = 392,
                        syncType = SyncType.SYNCHRONOUS),
                ),
            ),
            clockSupportedRates = listOf(44100 to 44100, 48000 to 48000, 88200 to 88200),
        )
        assertEquals(setOf(44100, 48000, 88200), OutputDevices.dsdSupportedRates(capabilities, OutputSnapshot(), null))
    }

    @Test
    fun `dsd rates drop when no endpoint can carry them`() {
        // A 64-byte full-speed endpoint carries no stereo PCM packet at these rates, so the
        // clock's declared rates must not be offered as conversion targets.
        val capabilities = UsbDeviceCapabilities(
            deviceName = "small", vendorId = 1, productId = 1,
            topology = UacPlaybackTopology(
                configurationValue = 1, controlInterfaceNumber = 0, streamingInterfaceNumber = 1,
                uacVersion = 2, clockSourceId = 1, outputFeatureUnitId = -1, mixerUnitId = -1,
                mixerInputChannelBase = -1, powerDomainId = -1, powerDomainD1RecoveryUs = 0,
                powerDomainD2RecoveryUs = 0, channelCount = 2,
                formats = listOf(
                    UacStreamFormat(
                        alternateSetting = 1, bitResolution = 24, subslotSize = 3,
                        clusterDescriptorId = -1, endpointAddress = 0x01, maxPacketSize = 64,
                        syncType = SyncType.SYNCHRONOUS),
                ),
            ),
            clockSupportedRates = listOf(44100 to 44100, 88200 to 88200),
        )
        assertEquals(emptySet<Int>(), OutputDevices.dsdSupportedRates(capabilities, OutputSnapshot(), null))
    }
}
