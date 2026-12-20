package com.mytv.app.data

import android.content.Context
import android.util.Log
import com.mytv.app.App
import com.mytv.app.network.TurboNetworkFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class XtreamAccountStatus(
    val status: String,
    val expirationFormatted: String,
    val activeConnections: String,
    val maxConnections: String,
    val upstreamHost: String,
    val serverBase: String,
    val username: String
)

/**
 * Gerenciador centralizado de credenciais Xtream Codes (conta padrão WDTECH + suporte a troca de servidor/usuário).
 */
object XtreamAccountManager {

    private const val TAG = "XtreamAccount"
    private const val PREFS_NAME = "wdtech_xtream_account"
    private const val KEY_SERVER = "server_base"
    private const val KEY_USER = "username"
    private const val KEY_PASS = "password"

    const val DEFAULT_SERVER = "http://cdn9.my:80"
    const val DEFAULT_USER = "726hjvc"
    const val DEFAULT_PASS = "693bjjz"

    private fun prefs(context: Context = App.instance) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getServerBase(context: Context = App.instance): String {
        val raw = prefs(context).getString(KEY_SERVER, DEFAULT_SERVER)?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_SERVER
        val withScheme = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "http://$raw"
        return withScheme.trimEnd('/')
    }

    fun getServerHost(context: Context = App.instance): String {
        return getServerBase(context)
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore(":")
            .substringBefore("/")
    }

    fun getUsername(context: Context = App.instance): String {
        return prefs(context).getString(KEY_USER, DEFAULT_USER)?.trim().orEmpty().ifEmpty { DEFAULT_USER }
    }

    fun getPassword(context: Context = App.instance): String {
        return prefs(context).getString(KEY_PASS, DEFAULT_PASS)?.trim().orEmpty().ifEmpty { DEFAULT_PASS }
    }

    fun isCustomAccount(context: Context = App.instance): Boolean {
        return getServerBase(context) != DEFAULT_SERVER ||
            getUsername(context) != DEFAULT_USER ||
            getPassword(context) != DEFAULT_PASS
    }

    fun saveAccount(context: Context, serverUrl: String, username: String, password: String) {
        val cleanServer = serverUrl.trim().trimEnd('/').let {
            if (it.isEmpty()) DEFAULT_SERVER
            else if (it.startsWith("http://") || it.startsWith("https://")) it
            else "http://$it"
        }
        prefs(context).edit()
            .putString(KEY_SERVER, cleanServer)
            .putString(KEY_USER, username.trim().ifEmpty { DEFAULT_USER })
            .putString(KEY_PASS, password.trim().ifEmpty { DEFAULT_PASS })
            .apply()
    }

    fun resetToDefault(context: Context) {
        prefs(context).edit().clear().apply()
    }

    suspend fun fetchAccountStatus(context: Context = App.instance): XtreamAccountStatus? = withContext(Dispatchers.IO) {
        try {
            val base = getServerBase(context)
            val user = getUsername(context)
            val pass = getPassword(context)
            val url = "$base/player_api.php?username=$user&password=$pass"

            val client = TurboNetworkFactory.getOkHttpClient(context)
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "IPTVSmartersPro/3.1.5 VLC/3.0.18")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isEmpty()) return@withContext null

                val root = JSONObject(body)
                val ui = root.optJSONObject("user_info") ?: return@withContext null
                val si = root.optJSONObject("server_info")

                val rawStatus = ui.optString("status", "Active")
                val statusPt = when (rawStatus.lowercase()) {
                    "active" -> "Ativa ✅"
                    "expired" -> "Expirada ❌"
                    "banned" -> "Suspensa ❌"
                    else -> rawStatus
                }

                val expEpochStr = ui.optString("exp_date", "")
                val expFormatted = try {
                    val sec = expEpochStr.toLongOrNull()
                    if (sec != null && sec > 0) {
                        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).apply {
                            timeZone = TimeZone.getTimeZone("America/Sao_Paulo")
                        }
                        sdf.format(Date(sec * 1000L))
                    } else "Ilimitada"
                } catch (_: Exception) {
                    "Ativa"
                }

                val activeCons = ui.optString("active_cons", "0")
                val maxCons = ui.optString("max_connections", "1")
                val upstream = si?.optString("url", "")?.trim().orEmpty().ifEmpty { getServerHost(context) }

                XtreamAccountStatus(
                    status = statusPt,
                    expirationFormatted = expFormatted,
                    activeConnections = activeCons,
                    maxConnections = maxCons,
                    upstreamHost = upstream,
                    serverBase = base,
                    username = user
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Falha ao consultar status da conta: ${t.message}")
            null
        }
    }
}
