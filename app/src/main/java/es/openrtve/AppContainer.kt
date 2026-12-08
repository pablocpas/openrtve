package es.openrtve

import android.content.Context
import es.openrtve.data.AppSettings
import es.openrtve.data.AppUpdates
import es.openrtve.data.DeepLinkResolver
import es.openrtve.data.DefaultCatalogRepository
import es.openrtve.data.DrmTokenClient
import es.openrtve.data.Favorites
import es.openrtve.data.OfficialClient
import es.openrtve.data.OfficialVersionCheck
import es.openrtve.data.RawDocumentCache
import es.openrtve.data.RtveJsonParser
import es.openrtve.data.SafeHttpsClient
import es.openrtve.data.WatchHistory
import es.openrtve.domain.PlaybackResolver
import es.openrtve.domain.RtveHostPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val hostPolicy = RtveHostPolicy()
    /** Único cliente de red de la app: lo comparten catálogo, licencias DRM e imágenes. */
    val okHttpClient: OkHttpClient = SafeHttpsClient.buildOkHttpClient(hostPolicy)
    /** Imágenes: como las pide la oficial (Glide), con `Dalvik/...` (`http.agent`). */
    val imageHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .addInterceptor { chain ->
            val agent = OfficialClient.imageUserAgent
            val request = if (agent != null && chain.request().header("User-Agent") == null) {
                chain.request().newBuilder().header("User-Agent", agent).build()
            } else {
                chain.request()
            }
            chain.proceed(request)
        }
        .build()
    private val httpClient = SafeHttpsClient(okHttpClient, hostPolicy)
    /** Versión oficial a anunciar: la guardada se adopta antes de la primera petición y se refresca al arrancar. */
    private val officialVersion = OfficialVersionCheck(context, httpClient)
    val documentCache = RawDocumentCache(context.cacheDir.resolve("catalog"))
    val catalogRepository = DefaultCatalogRepository(
        httpClient = httpClient,
        parser = RtveJsonParser(),
        cache = documentCache,
    )
    val settings = AppSettings(context)
    /** Versiones nuevas desde GitHub Releases; usa su propio cliente restringido a GitHub. */
    val updates = AppUpdates(context, okHttpClient, settings)
    val deepLinkResolver = DeepLinkResolver(catalogRepository)
    val watchHistory = WatchHistory(context.filesDir.resolve("watch-history.json"))
    val favorites = Favorites(context.filesDir.resolve("favorites.json"))
    val playbackResolver = PlaybackResolver()
    val drmTokenClient = DrmTokenClient(httpClient)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch { officialVersion.refresh() }
    }
}
