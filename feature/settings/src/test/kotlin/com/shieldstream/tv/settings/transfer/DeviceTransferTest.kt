package com.shieldstream.tv.settings.transfer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.shieldstream.tv.domain.BackupRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.ExtraPrefs
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Inet4Address
import java.net.NetworkInterface

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceTransferTest {
    @Test fun `sender announces KasiCine and receiver imports only with valid code`() {
        val nsd = mockk<NsdManager>(relaxed = true)
        val context = mockk<Context>()
        val advertised = slot<NsdServiceInfo>()
        every { context.getSystemService(Context.NSD_SERVICE) } returns nsd
        every { nsd.registerService(capture(advertised), any(), any()) } returns Unit
        val settings = mockk<SettingsRepository>()
        every { settings.currentExtras } returns ExtraPrefs()
        val origin = mockk<BackupRepository>()
        val target = mockk<BackupRepository>(relaxed = true)
        val fixture = "synthetic sealed backup".toByteArray()
        every { origin.exportSealed(any()) } returns fixture
        val sender = DeviceTransfer(context, origin, settings)
        val receiver = DeviceTransfer(context, target, settings)
        try {
            val code = sender.startSending()
            assertEquals("KasiCine", advertised.captured.serviceName)
            assertEquals("_bambiconfig._tcp.", advertised.captured.serviceType)
            val host = NetworkInterface.getNetworkInterfaces().toList()
                .sortedBy { if (it.name == "wlan0") 0 else if (it.name == "eth0") 1 else 2 }
                .flatMap { it.inetAddresses.toList() }
                .first { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }.hostAddress!!
            val peer = TransferPeer(advertised.captured.serviceName, host, advertised.captured.port, legacyName = false)
            assertEquals(DeviceTransfer.ReceiveResult.WrongCode, receiver.receive(peer, "000000"))
            verify(exactly = 0) { target.importSealed(any(), any()) }
            assertEquals(DeviceTransfer.ReceiveResult.Done, receiver.receive(peer, code))
            verify(exactly = 1) { target.importSealed(fixture, code) }
            assertTrue(sender.sent.value)
            every { settings.currentExtras } returns ExtraPrefs(tvName = "Salón")
            sender.startSending()
            assertEquals("Salón", advertised.captured.serviceName)
        } finally {
            sender.stopSending()
        }
    }
}
