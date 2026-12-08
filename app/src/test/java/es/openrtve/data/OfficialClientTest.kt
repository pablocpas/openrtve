package es.openrtve.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialClientTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `version validation accepts dotted numbers and rejects header injection`() {
        assertTrue(OfficialClient.isVersion("8.9.3"))
        assertTrue(OfficialClient.isVersion("8.10"))
        assertTrue(OfficialClient.isVersion("1.8.1"))
        assertFalse(OfficialClient.isVersion(""))
        assertFalse(OfficialClient.isVersion("8.9.3\r\nX-Test: 1"))
        assertFalse(OfficialClient.isVersion("8.9.3-beta"))
        assertFalse(OfficialClient.isVersion("abc"))
    }

    @Test
    fun `version comparison compares numerically segment by segment`() {
        assertTrue(OfficialClient.compareVersions("8.10.0", "8.9.3") > 0)
        assertTrue(OfficialClient.compareVersions("8.9.3", "8.9.3") == 0)
        assertTrue(OfficialClient.compareVersions("8.8.1", "8.9.3") < 0)
        assertTrue(OfficialClient.compareVersions("9.0", "8.9.3") > 0)
    }

    @Test
    fun `estructura parser reads appversion android and ignores null or missing`() {
        assertEquals(
            "9.1.0",
            OfficialVersionCheck.parseEstructuraAndroidVersion(json, """{"appversion":{"android":"9.1.0"}}"""),
        )
        assertNull(OfficialVersionCheck.parseEstructuraAndroidVersion(json, """{"appversion":null}"""))
        assertNull(OfficialVersionCheck.parseEstructuraAndroidVersion(json, """{"version":1}"""))
        assertNull(OfficialVersionCheck.parseEstructuraAndroidVersion(json, """{"appversion":{"android":"bad"}}"""))
    }

    @Test
    fun `chooseVersion only moves forward and ignores invalid or older values`() {
        assertEquals("8.9.3", OfficialVersionCheck.chooseVersion("8.9.3", null))
        assertEquals("8.9.3", OfficialVersionCheck.chooseVersion("8.9.3", "8.8.1"))
        assertEquals("8.9.3", OfficialVersionCheck.chooseVersion("8.9.3", "invalid"))
        assertEquals("8.10.0", OfficialVersionCheck.chooseVersion("8.9.3", "8.10.0"))
    }

    @Test
    fun `player user agent follows media3 format`() {
        assertEquals(
            "App-RtvePlay-Android/${OfficialClient.version} (Linux;Android 14) AndroidXMedia3/${OfficialClient.MEDIA3_VERSION}",
            OfficialClient.playerUserAgent("14"),
        )
    }
}
