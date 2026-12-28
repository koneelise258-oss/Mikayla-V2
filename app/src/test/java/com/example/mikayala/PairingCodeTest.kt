package com.example.mikayala

import com.example.mikayala.ui.components.parsePairingCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingCodeTest {

    @Test
    fun acceptsValidPairingCode() {
        assertEquals("MIK-AB12", parsePairingCode("MIK-AB12"))
        assertEquals("MIK-0Z9X", parsePairingCode("  mik-0z9x  "))
        assertEquals("MIK-1234", parsePairingCode("MIK-1234\n"))
    }

    @Test
    fun rejectsInvalidPairingCodes() {
        assertNull(parsePairingCode(""))
        assertNull(parsePairingCode("   "))
        assertNull(parsePairingCode("LOVE26"))
        assertNull(parsePairingCode("MIK-123"))
        assertNull(parsePairingCode("MIK-12345"))
        assertNull(parsePairingCode("MIK-AB_1"))
        assertNull(parsePairingCode("MIKAYALA_QR_CONNECTED"))
        assertNull(parsePairingCode("MIK-CONNECT2|abc"))
        assertNull(parsePairingCode("https://example.com/MIK-AB12"))
    }
}
