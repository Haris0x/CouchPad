package com.projectp.tvremote.ui.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingInputTest {

    @Test
    fun codeIsUppercasedAndLimitedToSixHexChars() {
        assertEquals("ABC123", normalizePairingCode("abc123"))
        assertEquals("ABC123", normalizePairingCode("abc1234f"))
        assertEquals("A1F", normalizePairingCode(" a-1 g f "))
        assertEquals("", normalizePairingCode("xyz"))
        assertEquals("", normalizePairingCode(""))
    }

    @Test
    fun ipv4AddressesAreValidHosts() {
        assertTrue(isValidHost("192.168.1.20"))
        assertTrue(isValidHost(" 10.0.0.1 "))
        assertTrue(isValidHost("0.0.0.0"))
        assertTrue(isValidHost("255.255.255.255"))
    }

    @Test
    fun malformedIpv4IsInvalid() {
        assertFalse(isValidHost("256.1.1.1"))
        assertFalse(isValidHost("192.168.1"))
        assertFalse(isValidHost("192.168.1.1.1"))
        assertFalse(isValidHost("192.168..1"))
        assertFalse(isValidHost("1.2.3.-4"))
    }

    @Test
    fun hostnamesAreValid() {
        assertTrue(isValidHost("chromecast"))
        assertTrue(isValidHost("living-room-tv.local"))
        assertTrue(isValidHost("Chromecast-1.lan"))
    }

    @Test
    fun badHostnamesAreInvalid() {
        assertFalse(isValidHost(""))
        assertFalse(isValidHost("   "))
        assertFalse(isValidHost("-tv"))
        assertFalse(isValidHost("tv-"))
        assertFalse(isValidHost("tv..local"))
        assertFalse(isValidHost("my tv"))
        assertFalse(isValidHost("tv_box"))
        assertFalse(isValidHost("http://192.168.1.2"))
        assertFalse(isValidHost("a".repeat(64)))
        assertFalse(isValidHost("123.456")) // all-numeric labels are treated as an IPv4 attempt
    }
}
