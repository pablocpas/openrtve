package es.openrtve.data

import android.os.Build

/**
 * Cabeceras con las que se identifica la app oficial de RTVE Play (`rtve.tablet.android`)
 * en cada tipo de petición, sacadas de su APK. Se actualizan manualmente cuando
 * `tools/vigilancia_apk.py` avisa de una versión nueva.
 */
object OfficialClient {
    /** Versión del APK oficial con la que se compiló OpenRTVE. */
    const val VERSION = "8.9.3"

    /** Media3 del reproductor oficial (sacado del APK 8.9.3). */
    const val MEDIA3_VERSION = "1.8.1"

    /** Cabecera `User-Agent` que envían las interfaces Retrofit (`Clients`) de RTVE Play. */
    const val API_USER_AGENT = "App-RtvePlay-Android-$VERSION"

    /** Cabecera de cliente que `VodPreviewsWSClient` envía a `videopreviews.rtve.es`. */
    const val PREVIEWS_CUSTOMER_HEADER = "tiivii-previews-customer-id"
    const val PREVIEWS_CUSTOMER_ID = "rtve"

    /**
     * Manifiestos y segmentos de vídeo. `VodPlayer`/`LivePlayer` los piden con
     * `Util.getUserAgent(context, "App-RtvePlay-Android")` de su Media3.
     */
    val playerUserAgent: String
        get() = playerUserAgent(Build.VERSION.RELEASE)

    fun playerUserAgent(androidRelease: String): String =
        "App-RtvePlay-Android/$VERSION (Linux;Android $androidRelease) AndroidXMedia3/$MEDIA3_VERSION"

    /** Imágenes. Glide sin configurar en el APK oficial manda el `http.agent` del sistema (`Dalvik/...`). */
    val imageUserAgent: String?
        get() = System.getProperty("http.agent")?.takeIf { it.isNotBlank() }
}
