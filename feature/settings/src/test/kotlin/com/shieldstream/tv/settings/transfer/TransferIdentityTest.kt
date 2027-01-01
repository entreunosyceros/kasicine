package com.shieldstream.tv.settings.transfer

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferIdentityTest {
    @Test fun defaultAndCustomSenderNames() {
        assertEquals("KasiCine", transferServiceName(null))
        assertEquals("KasiCine", transferServiceName("  "))
        assertEquals("Salón", transferServiceName("Salón"))
    }

    @Test fun legacySenderDisplayPreservesDiscoveryIdentity() {
        val peer = TransferPeer("Bambi · PONT", "192.0.2.1", 1234)
        assertEquals("KasiCine · PONT", peer.displayName)
        assertEquals("Bambi · PONT", peer.name)
        assertEquals("Bambi · PONT", peer.copy(legacyName = false).displayName)
        assertEquals("Salón", peer.copy(name = "Salón").displayName)
        assertEquals("KasiCine", peer.copy(name = "KasiCine").displayName)
    }
}
