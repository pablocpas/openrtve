package es.openrtve.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import es.openrtve.domain.RtveUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Comprueba `appversion.android` en `estructura.json`, igual que `SplashActivity` en el
 * APK oficial de RTVE Play. Si RTVE publica una versión superior a la compilada, se
 * adopta y se guarda en `SharedPreferences` para los siguientes arranques; no consulta
 * ningún servicio ajeno a RTVE.
 */
class OfficialVersionCheck(
    context: Context,
    private val rtveClient: TextHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        OfficialClient.adopt(prefs.getString(KEY_VERSION, null))
    }

    /** Consulta `estructura.json` y adopta `appversion.android` si es superior. Un fallo deja la que había. */
    suspend fun refresh() {
        val raw = try {
            runInterruptible(Dispatchers.IO) { rtveClient.get(RtveUrls.REMOTE_CONFIG) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return

        val remote = parseEstructuraAndroidVersion(json, raw) ?: return
        val chosen = chooseVersion(OfficialClient.version, remote)
        OfficialClient.adopt(chosen)
        prefs.edit { putString(KEY_VERSION, OfficialClient.version) }
    }

    companion object {
        private const val PREFS_NAME = "official_client"
        private const val KEY_VERSION = "version"

        fun parseEstructuraAndroidVersion(json: Json, raw: String): String? {
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
            val appVersion = root["appversion"] as? JsonObject ?: return null
            return (appVersion["android"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(OfficialClient::isVersion)
        }

        fun chooseVersion(current: String, candidate: String?): String =
            if (candidate != null && OfficialClient.isVersion(candidate) &&
                OfficialClient.compareVersions(candidate, current) > 0
            ) {
                candidate
            } else {
                current
            }
    }
}
