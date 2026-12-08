package es.openrtve.data

import org.junit.Assert.assertEquals
import org.junit.Test

class OfficialClientTest {
    @Test
    fun `api and player user agents match official rtve play format`() {
        assertEquals("App-RtvePlay-Android-${OfficialClient.VERSION}", OfficialClient.API_USER_AGENT)
        assertEquals(
            "App-RtvePlay-Android/${OfficialClient.VERSION} (Linux;Android 14) AndroidXMedia3/${OfficialClient.MEDIA3_VERSION}",
            OfficialClient.playerUserAgent("14"),
        )
    }
}
