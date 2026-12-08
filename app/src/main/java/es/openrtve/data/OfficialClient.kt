package es.openrtve.data

import android.os.Build

/**
 * Cómo se identifica la app oficial de RTVE Play (`rtve.tablet.android`) en cada tipo
 * de petición, sacado de su APK. Al actualizar la versión imitada conviene revisar
 * [VERSION], [MEDIA3_VERSION], [apiUserAgent] y [playerUserAgent].
 */
object OfficialClient {
    /** Versión del APK oficial con la que se compiló OpenRTVE. */
    const val VERSION = "8.9.3"

    /** Media3 del reproductor oficial (sacado del APK 8.9.3). */
    const val MEDIA3_VERSION = "1.8.1"

    /** Cabecera de cliente que `VodPreviewsWSClient` envía a `videopreviews.rtve.es`. */
    const val PREVIEWS_CUSTOMER_HEADER = "tiivii-previews-customer-id"
    const val PREVIEWS_CUSTOMER_ID = "rtve"

    /**
     * Versión oficial presentada en las cabeceras. Empieza en [VERSION] y solo sube
     * mediante [adopt] si RTVE publica una versión mayor en `appversion.android` de
     * `estructura.json` (como comprueba `SplashActivity` en el APK oficial).
     */
    @Volatile
    var version: String = VERSION
        private set

    /** Adopta [candidate] si es una versión válida y no anterior a la compilada. */
    fun adopt(candidate: String?) {
        if (candidate == null || !isVersion(candidate)) return
        if (compareVersions(candidate, VERSION) >= 0) version = candidate
    }

    /** Cabecera `User-Agent` que envían las interfaces Retrofit (`Clients`) de RTVE Play. */
    val apiUserAgent: String
        get() = "App-RtvePlay-Android-$version"

    /**
     * Manifiestos y segmentos de vídeo. `VodPlayer`/`LivePlayer` los piden con
     * `Util.getUserAgent(context, "App-RtvePlay-Android")` de su Media3.
     */
    val playerUserAgent: String
        get() = playerUserAgent(Build.VERSION.RELEASE)

    fun playerUserAgent(androidRelease: String): String =
        "App-RtvePlay-Android/$version (Linux;Android $androidRelease) AndroidXMedia3/$MEDIA3_VERSION"

    /** Imágenes. Glide sin configurar en el APK oficial manda el `http.agent` del sistema (`Dalvik/...`). */
    val imageUserAgent: String?
        get() = System.getProperty("http.agent")?.takeIf { it.isNotBlank() }

    /** Solo números separados por puntos: lo que acaba en una cabecera no admite otra cosa. */
    internal fun isVersion(value: String): Boolean = VERSION_PATTERN.matches(value)

    /** Compara `8.9.3` con `8.10`, número a número. */
    internal fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }

    private val VERSION_PATTERN = Regex("""\d{1,3}(\.\d{1,4}){1,3}""")
}
