package com.mytv.app.utils

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.view.View
import android.view.Window
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String
)

object AppUpdateManager {

    private const val TAG = "AppUpdateManager"
    const val GITHUB_UPDATE_URL = "https://raw.githubusercontent.com/denneritba/wdtech-tv/main/version.json"
    const val GITHUB_UPDATE_URL_FALLBACK = "https://raw.githubusercontent.com/denneritba/wdtech-tv/master/version.json"
    const val GITHUB_RELEASES_API = "https://api.github.com/repos/denneritba/wdtech-tv/releases/latest"

    private var activeDownloadJob: Job? = null

    private fun isNewerVersion(remoteName: String, currentName: String): Boolean {
        val rParts = remoteName.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val cParts = currentName.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun checkForUpdates(activity: Activity, isManualCheck: Boolean = false) {
        CoroutineScope(Dispatchers.IO).launch {
            val currentVersionCode = getCurrentVersionCode(activity)
            val currentVersionName = getCurrentVersionName(activity)
            val cacheBuster = System.currentTimeMillis()
            val okClient = com.mytv.app.network.TurboNetworkFactory.getOkHttpClient(activity)

            var info: UpdateInfo? = null
            var lastError: String? = null

            // 1. Tenta raw.githubusercontent.com (main e master) com anti-cache e DoH Cloudflare
            for (baseUrl in listOf(GITHUB_UPDATE_URL, GITHUB_UPDATE_URL_FALLBACK)) {
                try {
                    val req = okhttp3.Request.Builder()
                        .url("$baseUrl?t=$cacheBuster")
                        .header("User-Agent", "WDTECH-TV/$currentVersionName")
                        .header("Cache-Control", "no-cache, no-store")
                        .header("Pragma", "no-cache")
                        .build()
                    okClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val responseText = resp.body?.string().orEmpty()
                            if (responseText.isNotEmpty()) {
                                val json = JSONObject(responseText)
                                info = UpdateInfo(
                                    versionCode = json.optInt("versionCode", 0),
                                    versionName = json.optString("versionName", currentVersionName),
                                    releaseNotes = json.optString("releaseNotes", "Existe uma nova atualização"),
                                    apkUrl = json.optString("apkUrl", "")
                                )
                            }
                        } else {
                            lastError = "HTTP ${resp.code}"
                        }
                    }
                    if (info != null) break
                } catch (e: Exception) {
                    lastError = e.javaClass.simpleName + ": " + (e.message ?: "erro")
                    Log.w(TAG, "Checagem ($baseUrl): $lastError")
                }
            }

            // 2. Fallback via GitHub Releases API (usa certificado Sectigo, contorna bloqueio ou SSL em raw.githubusercontent.com)
            if (info == null) {
                try {
                    val req = okhttp3.Request.Builder()
                        .url(GITHUB_RELEASES_API)
                        .header("User-Agent", "WDTECH-TV/$currentVersionName")
                        .header("Accept", "application/vnd.github.v3+json")
                        .header("Cache-Control", "no-cache")
                        .build()
                    okClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val rel = JSONObject(body)
                            val tag = rel.optString("tag_name", "").removePrefix("v").trim()
                            val assets = rel.optJSONArray("assets")
                            var apkUrl = ""
                            if (assets != null) {
                                for (i in 0 until assets.length()) {
                                    val a = assets.getJSONObject(i)
                                    val name = a.optString("name", "")
                                    if (name.endsWith(".apk")) {
                                        apkUrl = a.optString("browser_download_url", "")
                                        break
                                    }
                                }
                            }
                            if (tag.isNotEmpty() && apkUrl.isNotEmpty()) {
                                info = UpdateInfo(
                                    versionCode = if (isNewerVersion(tag, currentVersionName)) currentVersionCode + 1 else currentVersionCode,
                                    versionName = tag,
                                    releaseNotes = "Existe uma nova atualização",
                                    apkUrl = apkUrl
                                )
                            }
                        } else {
                            lastError = "API HTTP ${resp.code}"
                        }
                    }
                } catch (e: Exception) {
                    lastError = e.javaClass.simpleName + ": " + (e.message ?: "erro")
                    Log.w(TAG, "Checagem API: $lastError")
                }
            }

            val resolvedInfo = info
            val resolvedError = lastError
            withContext(Dispatchers.Main) {
                if (activity.isFinishing || activity.isDestroyed) return@withContext

                val hasUpdate = resolvedInfo != null &&
                    resolvedInfo.apkUrl.isNotEmpty() &&
                    (resolvedInfo.versionCode > currentVersionCode || isNewerVersion(resolvedInfo.versionName, currentVersionName))

                if (hasUpdate && resolvedInfo != null) {
                    showUpdateAvailableDialog(activity, resolvedInfo, currentVersionName)
                } else if (isManualCheck) {
                    if (resolvedInfo == null) {
                        Toast.makeText(activity, "Erro ao verificar atualização (${resolvedError ?: "sem conexão"})", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(activity, "Você já está na versão mais recente (v$currentVersionName)!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun showUpdateAvailableDialog(activity: Activity, info: UpdateInfo, currentVersionName: String) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(com.mytv.app.R.layout.dialog_update_available)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val txtTitle = dialog.findViewById<TextView>(com.mytv.app.R.id.txt_update_title)
        val btnConfirm = dialog.findViewById<Button>(com.mytv.app.R.id.btn_update_confirm)
        val btnDismiss = dialog.findViewById<Button>(com.mytv.app.R.id.btn_update_dismiss)

        txtTitle?.text = "Existe uma nova atualização"

        btnConfirm?.apply {
            text = "SIM"
            setOnClickListener {
                dialog.dismiss()
                startDownloadAndInstall(activity, info)
            }
        }

        btnDismiss?.apply {
            text = "NÃO"
            setOnClickListener {
                dialog.dismiss()
            }
        }

        dialog.show()
        btnConfirm?.requestFocus()
    }

    private fun startDownloadAndInstall(activity: Activity, info: UpdateInfo) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(com.mytv.app.R.layout.dialog_download_progress)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCancelable(false)

        val txtSubtitle = dialog.findViewById<TextView>(com.mytv.app.R.id.txt_download_subtitle)
        val pbProgress = dialog.findViewById<ProgressBar>(com.mytv.app.R.id.pb_download_progress)
        val txtPercent = dialog.findViewById<TextView>(com.mytv.app.R.id.txt_download_percent)
        val txtBytes = dialog.findViewById<TextView>(com.mytv.app.R.id.txt_download_bytes)
        val btnCancel = dialog.findViewById<Button>(com.mytv.app.R.id.btn_download_cancel)

        txtSubtitle.text = "Baixando WDTECH TV v${info.versionName}..."

        btnCancel.setOnClickListener {
            activeDownloadJob?.cancel()
            dialog.dismiss()
            Toast.makeText(activity, "Download cancelado.", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
        btnCancel.requestFocus()

        activeDownloadJob = CoroutineScope(Dispatchers.IO).launch {
            var input: InputStream? = null
            var output: FileOutputStream? = null
            var okResp: okhttp3.Response? = null

            try {
                val apkFile = File(
                    activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "wdtech_tv_${info.versionName}.apk"
                )

                if (apkFile.exists()) {
                    apkFile.delete()
                }

                val dlClient = com.mytv.app.network.TurboNetworkFactory.getOkHttpClient(activity)
                    .newBuilder()
                    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()

                val req = okhttp3.Request.Builder()
                    .url(info.apkUrl)
                    .header("User-Agent", "Mozilla/5.0 (Android TV; WDTECH)")
                    .build()

                okResp = dlClient.newCall(req).execute()
                if (!okResp.isSuccessful) {
                    throw Exception("HTTP ${okResp.code}")
                }
                val body = okResp.body ?: throw Exception("Resposta vazia do servidor.")
                val totalLength = body.contentLength()
                val inStream = body.byteStream()
                input = inStream
                output = FileOutputStream(apkFile)

                val buffer = ByteArray(16384)
                var downloaded: Long = 0
                var count: Int
                var lastUpdate = 0L

                while (inStream.read(buffer).also { count = it } != -1) {
                    output.write(buffer, 0, count)
                    downloaded += count

                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 100 || (totalLength > 0 && downloaded == totalLength)) {
                        lastUpdate = now
                        val percent = if (totalLength > 0) ((downloaded * 100) / totalLength).toInt() else 0
                        val mbDownloaded = downloaded / (1024f * 1024f)
                        val mbTotal = if (totalLength > 0) totalLength / (1024f * 1024f) else 0f

                        withContext(Dispatchers.Main) {
                            pbProgress.progress = percent
                            txtPercent.text = "$percent%"
                            txtBytes.text = String.format(Locale.US, "%.1f MB / %.1f MB", mbDownloaded, mbTotal)
                        }
                    }
                }

                output.flush()

                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    Toast.makeText(activity, "Download concluído! Abrindo instalador...", Toast.LENGTH_SHORT).show()
                    installApk(activity, apkFile)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Erro download: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    dialog.dismiss()
                    Toast.makeText(
                        activity,
                        "Não foi possível baixar a atualização pela nuvem.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                try {
                    input?.close()
                    output?.close()
                    okResp?.close()
                } catch (_: Exception) {}
            }
        }
    }

    fun installApk(context: Context, apkFile: File) {
        try {
            if (!apkFile.exists()) return
            val apkUri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Falha instalador: ${e.message}")
        }
    }

    private fun getCurrentVersionCode(context: Context): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionCode
            }
        } catch (e: Exception) { 0 }
    }

    private fun getCurrentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.1.3"
        } catch (e: Exception) { "2.1.3" }
    }
}
