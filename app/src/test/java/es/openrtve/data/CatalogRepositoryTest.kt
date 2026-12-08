package es.openrtve.data

import es.openrtve.domain.RtveUrls
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CatalogRepositoryTest {
    private var now = 1_000_000L
    private val client = ScriptedClient()
    private val repository = DefaultCatalogRepository(
        httpClient = client,
        parser = RtveJsonParser(),
        cache = RawDocumentCache(Files.createTempDirectory("openrtve-cache").toFile()),
        nowMillis = { now },
    )

    @Test
    fun `fresh cache is served without touching the network`() = runBlocking {
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        client.response = { home("Segunda") }
        now += 60_000
        val result = repository.loadPortada(RtveUrls.TV_HOME)

        assertEquals("Primera", result.value.title)
        assertEquals(1, client.calls)
        assertFalse(result.isStale)
    }

    @Test
    fun `expired cache goes to the network and force refresh ignores freshness`() = runBlocking {
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        client.response = { home("Segunda") }
        now += 3 * 60_000
        assertEquals("Segunda", repository.loadPortada(RtveUrls.TV_HOME).value.title)

        client.response = { home("Tercera") }
        assertEquals("Tercera", repository.loadPortada(RtveUrls.TV_HOME, forceRefresh = true).value.title)
        assertEquals(3, client.calls)
    }

    @Test
    fun `network failure falls back to a stale copy and is reported as such`() = runBlocking {
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        client.response = { throw IOException("offline") }
        now += 6 * 60 * 60_000
        val result = repository.loadPortada(RtveUrls.TV_HOME)

        assertEquals("Primera", result.value.title)
        assertTrue(result.isStale)
    }

    @Test
    fun `an unchanged etag revalidates without downloading and keeps the copy fresh`() = runBlocking {
        client.etag = "W/\"abc\""
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        now += 3 * 60_000
        client.response = { error("no debería descargar") }
        val result = repository.loadPortada(RtveUrls.TV_HOME)

        assertEquals("Primera", result.value.title)
        assertEquals("W/\"abc\"", client.lastRequestedEtag)
        assertFalse(result.isStale)

        // Tras el 304 la copia vuelve a contar como fresca: sin red hasta que caduque.
        now += 60_000
        repository.loadPortada(RtveUrls.TV_HOME)
        assertEquals(2, client.calls)
    }

    @Test
    fun `cached only returns any local copy without network and fails when there is none`() = runBlocking {
        try {
            repository.loadPortada(RtveUrls.TV_HOME, cachedOnly = true)
            fail("sin copia local")
        } catch (_: NotCachedException) {
        }
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        now += 3 * 60 * 60_000
        val copy = repository.loadPortada(RtveUrls.TV_HOME, cachedOnly = true)
        assertEquals("Primera", copy.value.title)
        assertTrue("caducada pero disponible", copy.isStale)
        assertEquals(1, client.calls)
    }

    @Test
    fun `too old cache is not used and the network error surfaces`() = runBlocking {
        client.response = { home("Primera") }
        repository.loadPortada(RtveUrls.TV_HOME)

        client.response = { throw IOException("offline") }
        now += 48 * 60 * 60_000
        try {
            repository.loadPortada(RtveUrls.TV_HOME)
            fail("expected the network error")
        } catch (error: IOException) {
            assertEquals("offline", error.message)
        }
    }

    @Test
    fun `program extras request only fragments and previews`() = runBlocking {
        client.response = { """{"page":{"number":1,"totalPages":1,"items":[]}}""" }

        repository.loadProgramExtras("169690")

        assertEquals(
            "https://api.rtve.es/api/programas/169690/videos.json?type=39978&type=39980&page=1&order=multimedia_date_emission%2Cdesc",
            client.lastUrl,
        )
    }

    @Test
    fun `program videos, search and related match official query layout`() = runBlocking {
        client.response = { """{"page":{"number":1,"totalPages":1,"items":[]}}""" }

        repository.loadProgramVideos("169690", page = 2)
        assertEquals(
            "https://api.rtve.es/api/programas/169690/videos.json?type=39816&page=2&order=multimedia_date_emission%2Cdesc",
            client.lastUrl,
        )

        repository.loadRelated(es.openrtve.domain.RelatedKind.FILM, "12345")
        assertEquals(
            "https://recomsys.rtve.es/recommendation/film?source=apps&item=/v/12345&did=&page=1",
            client.lastUrl,
        )

        client.response = { """{"programs":{"page":{"items":[]}},"videos":{"page":{"items":[]}}}""" }
        repository.search("la promesa")
        assertEquals(
            "https://api.rtve.es/api/search/results?search=la%20promesa&context=tve&tipology=video&type=completo",
            client.lastUrl,
        )
    }

    @Test
    fun `explore fetches only the config for the current device`() = runBlocking {
        client.response = { """{"television":{"menuBloques":[]}}""" }

        repository.loadExplore(tv = false)
        assertEquals(1, client.calls)
        assertEquals(RtveUrls.REMOTE_CONFIG, client.lastUrl)

        repository.loadExplore(tv = true)
        assertEquals(2, client.calls)
        assertEquals(RtveUrls.REMOTE_CONFIG_TV, client.lastUrl)
    }

    private fun home(title: String) = """{"title":"$title","rows":[]}"""

    private class ScriptedClient : TextHttpClient {
        var response: () -> String = { "{}" }
        var calls = 0
        var etag: String? = null
        var lastRequestedEtag: String? = null
        var lastUrl: String? = null

        override fun fetch(url: String, etag: String?): TextResponse {
            calls++
            lastUrl = url
            lastRequestedEtag = etag
            if (etag != null && etag == this.etag) return TextResponse(body = null, etag = etag)
            return TextResponse(body = response(), etag = this.etag)
        }
    }
}
