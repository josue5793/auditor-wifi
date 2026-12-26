package mx.cev.auditorwifi.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.cev.auditorwifi.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest

/**
 * Protocolo de actualización desde GitHub Releases.
 *
 * 1. Consulta GET /repos/{owner}/{repo}/releases/latest en la API de GitHub.
 * 2. Compara el tag (vX.Y.Z) contra BuildConfig.VERSION_NAME.
 * 3. Si hay versión nueva, descarga automáticamente el asset .apk de la release
 *    a la caché interna verificando tamaño y SHA-256 publicado por GitHub.
 * 4. Pide al usuario confirmar la instalación: Android no permite instalar
 *    en silencio fuera de Google Play o de un dispositivo administrado, así
 *    que el último toque siempre es del usuario.
 */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val sizeBytes: Long,
    val sha256: String,
    val releaseUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

class UpdateManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    var autoCheck: Boolean
        get() = prefs.getBoolean("auto_check", true)
        set(value) = prefs.edit().putBoolean("auto_check", value).apply()

    var autoDownload: Boolean
        get() = prefs.getBoolean("auto_download", true)
        set(value) = prefs.edit().putBoolean("auto_download", value).apply()

    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        // #35: un reintento ante timeout/red inestable; la auditoría local
        // puede saturar la red justo cuando se busca actualización.
        var lastError: IOException? = null
        var result: UpdateInfo? = null
        var done = false
        for (attempt in 0..1) {
            try {
                result = checkOnce()
                done = true
                break
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) Thread.sleep(1200)
            }
        }
        if (!done) throw lastError ?: IOException("Sin conexión")
        result
    }

    private fun checkOnce(): UpdateInfo? {
        val url = URL("https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "AuditorWifi/${BuildConfig.VERSION_NAME}")
        if (conn.responseCode == 404) return null
        if (conn.responseCode !in 200..299) error("GitHub respondió ${conn.responseCode}")
        val json = JSONObject(conn.inputStream.bufferedReader().readText())
        val tag = json.optString("tag_name").removePrefix("v")
        if (!isNewer(tag, BuildConfig.VERSION_NAME)) return null
        val assets = json.optJSONArray("assets") ?: return null
        var apk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name").endsWith(".apk", true)) { apk = asset; break }
        }
        val asset = apk ?: return null
        return UpdateInfo(
            version = tag,
            notes = json.optString("body"),
            apkUrl = asset.optString("browser_download_url"),
            apkName = asset.optString("name"),
            sizeBytes = asset.optLong("size"),
            sha256 = parseSha256Digest(asset.optString("digest")),
            releaseUrl = json.optString("html_url"),
        )
    }

    suspend fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        require(info.sha256.matches(Regex("[0-9a-f]{64}"))) {
            "La release no publica el SHA-256 del APK; no se descarga por seguridad."
        }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, safeApkName(info.apkName, info.version))
        if (target.exists() && info.sizeBytes > 0 && target.length() == info.sizeBytes) {
            if (sha256(target) == info.sha256) {
                onProgress(100)
                return@withContext target
            }
            target.delete()
        }
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "AuditorWifi/${BuildConfig.VERSION_NAME}")
        if (conn.responseCode !in 200..299) error("Descarga falló: HTTP ${conn.responseCode}")
        val total = if (info.sizeBytes > 0) info.sizeBytes else conn.contentLengthLong
        val temp = File(dir, target.name + ".part")
        var downloaded = 0L
        conn.inputStream.use { input ->
            temp.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    output.write(buffer, 0, n)
                    downloaded += n
                    if (total > 0) onProgress((downloaded * 100 / total).toInt().coerceIn(0, 100))
                }
            }
        }
        if (info.sizeBytes > 0 && downloaded != info.sizeBytes) {
            temp.delete()
            error("La descarga quedó incompleta ($downloaded de ${info.sizeBytes} bytes).")
        }
        if (sha256(temp) != info.sha256) {
            temp.delete()
            error("El APK descargado no coincide con el SHA-256 publicado; se descartó.")
        }
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "No se pudo guardar la actualización." }
        target
    }

    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission() {
        if (Build.VERSION.SDK_INT >= 26) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        /** Nombre seguro dentro de caché: sin rutas ni `../` (#11). */
        fun safeApkName(apkName: String, version: String): String {
            val name = File(apkName).name
            return if (name.endsWith(".apk", ignoreCase = true) && name.length > 4) name
            else "auditor-wifi-$version.apk"
        }

        /** Digest de la API de GitHub: `sha256:<hex>` (#11). */
        fun parseSha256Digest(digest: String): String =
            digest.trim().lowercase().removePrefix("sha256:")
                .takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: ""

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /** #35: nunca mostrar el error crudo («timeout») al usuario. */
        fun friendlyError(e: Throwable, downloading: Boolean = false): String = when (e) {
            is SocketTimeoutException, is UnknownHostException, is ConnectException, is IOException ->
                if (downloading) {
                    "No se pudo descargar la actualización; revisa tu conexión e inténtalo de nuevo."
                } else {
                    "No se pudo buscar actualización; revisa tu conexión e inténtalo de nuevo."
                }
            else -> e.message?.takeIf { it.isNotBlank() && it.any { c -> c == ' ' } }
                ?: "No se pudo completar la actualización; inténtalo de nuevo."
        }

        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
