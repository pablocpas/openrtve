package es.openrtve.data

import es.openrtve.BuildConfig
import es.openrtve.domain.RtveHostPolicy
import java.io.IOException
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Documento de texto con su validador de caché, o `body == null` si el servidor respondió 304. */
data class TextResponse(val body: String?, val etag: String?) {
    val notModified: Boolean get() = body == null
}

interface TextHttpClient {
    /** Si se pasa [etag], se envía `If-None-Match` y un 304 devuelve `body == null`. */
    fun fetch(url: String, etag: String? = null): TextResponse

    fun get(url: String): String = fetch(url).body ?: throw IOException("Respuesta vacía")
}

/**
 * Cliente HTTPS sobre un [OkHttpClient] compartido con Coil: una sola
 * conexión HTTP/2 para todas las peticiones, gzip y revalidación por ETag.
 * La allowlist se comprueba en cada salto de red, redirecciones incluidas.
 */
class SafeHttpsClient(
    okHttpClient: OkHttpClient,
    private val hostPolicy: RtveHostPolicy = RtveHostPolicy(),
    private val maxPayloadBytes: Long = 4L * 1024 * 1024,
) : TextHttpClient {
    // Las redirecciones se siguen a mano: algún feed de RTVE redirige a `http://`
    // y hay que elevarlo a HTTPS en lugar de aceptarlo o rechazarlo.
    private val client = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override fun fetch(url: String, etag: String?): TextResponse {
        var target = url
        repeat(MAX_REDIRECTS + 1) { hop ->
            val requestBuilder = Request.Builder()
                .url(target)
                .apply {
                    if (isPreviewsHost(target)) {
                        // VodPreviewsWSClient de la app oficial solo envía esta cabecera y el UA por defecto de OkHttp.
                        header(PREVIEWS_CUSTOMER_HEADER, PREVIEWS_CUSTOMER_ID)
                    } else {
                        header("User-Agent", USER_AGENT)
                    }
                    if (etag != null && hop == 0) header("If-None-Match", etag)
                }
            val request = requestBuilder.build()
            val document = client.newCall(request).readInterruptibly { response ->
                when {
                    response.code == 304 && etag != null -> TextResponse(body = null, etag = etag)
                    response.isRedirect -> {
                        if (hop == MAX_REDIRECTS) throw IOException("Demasiadas redirecciones")
                        val location = response.header("Location") ?: throw IOException("Redirección sin Location")
                        target = hostPolicy.sanitize(request.url.resolve(location)?.toString() ?: location)
                            ?: throw IOException("Redirección a un host no permitido")
                        null
                    }
                    !response.isSuccessful -> throw HttpStatusException(response.code)
                    else -> {
                        val source = response.body.source()
                        if (source.request(maxPayloadBytes + 1)) throw IOException("Respuesta demasiado grande")
                        TextResponse(body = source.readUtf8(), etag = response.header("ETag"))
                    }
                }
            }
            if (document != null) return document
        }
        throw IOException("No se pudo completar la petición")
    }

    /**
     * El callback consume y cierra toda la respuesta. Quien llama espera hasta el
     * final del cuerpo: una interrupción cancela también las lecturas de socket,
     * no solo la espera de cabeceras.
     */
    private fun <T> Call.readInterruptibly(read: (Response) -> T): T {
        val done = CountDownLatch(1)
        var result: Result<T>? = null
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                result = runCatching { response.use(read) }
                done.countDown()
            }

            override fun onFailure(call: Call, e: IOException) {
                result = Result.failure(e)
                done.countDown()
            }
        })
        try {
            done.await()
        } catch (interrupted: InterruptedException) {
            cancel()
            throw interrupted
        }
        return checkNotNull(result).getOrThrow()
    }

    companion object {
        /** Cabecera `User-Agent` que envían las interfaces Retrofit (`Clients`) de RTVE Play. */
        val USER_AGENT: String get() = OfficialClient.apiUserAgent
        /** Cabecera `User-Agent` propia para servicios ajenos a RTVE (actualizaciones en GitHub Releases). */
        val APP_USER_AGENT = "OpenRTVE-Android/${BuildConfig.VERSION_NAME}"
        const val PREVIEWS_CUSTOMER_HEADER = OfficialClient.PREVIEWS_CUSTOMER_HEADER
        const val PREVIEWS_CUSTOMER_ID = OfficialClient.PREVIEWS_CUSTOMER_ID
        private const val PREVIEWS_HOST = "videopreviews.rtve.es"
        private const val MAX_REDIRECTS = 3

        private fun isPreviewsHost(url: String): Boolean = runCatching {
            val uri = URI(url)
            uri.host.equals(PREVIEWS_HOST, ignoreCase = true) ||
                uri.path.orEmpty().endsWith(".vtt", ignoreCase = true)
        }.getOrDefault(false)

        /**
         * Peticiones simultáneas por host: en línea con el límite por defecto de OkHttp
         * en la app oficial (5) más el margen mínimo para compartir el pool entre catálogo
         * e imágenes sin generar ráfagas agresivas sobre `img.rtve.es` ni `api.rtve.es`.
         */
        private const val MAX_REQUESTS_PER_HOST = 6

        /** Cliente base de la app: timeouts y allowlist en cada salto. Lo comparten catálogo e imágenes. */
        fun buildOkHttpClient(hostPolicy: RtveHostPolicy): OkHttpClient = OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor(HostPolicyInterceptor(hostPolicy))
            .build()
    }

    private class HostPolicyInterceptor(private val hostPolicy: RtveHostPolicy) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            try {
                hostPolicy.requireAllowed(URI(chain.request().url.toString()))
            } catch (error: IllegalArgumentException) {
                throw IOException(error.message, error)
            }
            return chain.proceed(chain.request())
        }
    }
}

class HttpStatusException(val statusCode: Int) : IOException("HTTP $statusCode")
