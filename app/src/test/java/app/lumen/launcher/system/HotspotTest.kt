package app.lumen.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotTest {

    @Test
    fun qrTextForWpa2() {
        assertEquals("WIFI:T:WPA;S:Lumen;P:geheim123;;", wifiQrText("Lumen", WifiSecurity.WPA2, "geheim123"))
    }

    @Test
    fun qrTextEscapesSpecialCharacters() {
        assertEquals(
            "WIFI:T:WPA;S:a\\;b\\,c\\:d;P:p\\\\w\\\"x\\;y;;",
            wifiQrText("a;b,c:d", WifiSecurity.WPA2, "p\\w\"x;y"),
        )
    }

    @Test
    fun qrTextForOpenNetworkHasNoPassword() {
        assertEquals("WIFI:T:nopass;S:Gast;;", wifiQrText("Gast", WifiSecurity.OPEN, "ignoriert"))
        assertEquals("WIFI:T:nopass;S:Gast;;", wifiQrText("Gast", WifiSecurity.OWE, null))
    }

    @Test
    fun qrTextWpa3UsesWpaType() {
        assertEquals("WIFI:T:WPA;S:X;P:12345678;;", wifiQrText("X", WifiSecurity.WPA3, "12345678"))
    }

    @Test
    fun qrTextHiddenNetwork() {
        assertEquals("WIFI:T:WPA;S:X;P:12345678;H:true;;", wifiQrText("X", WifiSecurity.WPA2, "12345678", hidden = true))
    }

    @Test
    fun qrTextNotPossible() {
        assertNull(wifiQrText("X", WifiSecurity.WPA2, null))
        assertNull(wifiQrText("X", WifiSecurity.WPA2, ""))
        assertNull(wifiQrText("", WifiSecurity.OPEN, null))
        assertNull(wifiQrText("Firma", WifiSecurity.OTHER, "x"))
    }

    @Test
    fun qrTextKeepsUnicode() {
        assertEquals("WIFI:T:WPA;S:Café 📶;P:12345678;;", wifiQrText("Café 📶", WifiSecurity.WPA2, "12345678"))
    }

    @Test
    fun ssidRules() {
        assertTrue(WifiCredentials.validSsid("Lumen"))
        assertTrue(WifiCredentials.validSsid("x".repeat(32)))
        assertFalse(WifiCredentials.validSsid(""))
        assertFalse(WifiCredentials.validSsid("x".repeat(33)))
        assertFalse(WifiCredentials.validSsid("ä".repeat(17))) // 34 Byte in UTF-8
    }

    @Test
    fun passwordRules() {
        assertTrue(WifiCredentials.validPassword("12345678"))
        assertTrue(WifiCredentials.validPassword("a".repeat(63)))
        assertFalse(WifiCredentials.validPassword("1234567"))
        assertFalse(WifiCredentials.validPassword("a".repeat(64)))
        assertFalse(WifiCredentials.validPassword("passwört1"))
    }

    @Test
    fun mapsAndroidStates() {
        assertEquals(HotspotState.OFF, Hotspot.stateOf(11))
        assertEquals(HotspotState.TURNING_ON, Hotspot.stateOf(12))
        assertEquals(HotspotState.ON, Hotspot.stateOf(13))
        assertEquals(HotspotState.FAILED, Hotspot.stateOf(14))
        assertEquals(HotspotState.UNKNOWN, Hotspot.stateOf(-1))
    }

    @Test
    fun mapsTetheringResults() {
        assertEquals(HotspotResult.OK, Hotspot.resultOf(0))
        assertEquals(HotspotResult.NOT_ALLOWED, Hotspot.resultOf(11))
        assertEquals(HotspotResult.FAILED, Hotspot.resultOf(5))
        assertEquals(HotspotResult.FAILED, Hotspot.resultOf(-1))
    }

    @Test
    fun mapsBands() {
        assertEquals(setOf(HotspotBand.GHZ_2, HotspotBand.GHZ_5), Hotspot.bandsOf(3))
        assertEquals(emptySet<HotspotBand>(), Hotspot.bandsOf(0))
    }
}
