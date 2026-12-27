package com.makay.wallpaper.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.core.content.getSystemService
import com.makay.wallpaper.BuildConfig
import com.makay.wallpaper.MainActivity
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Makay Video Player ile aynı mantık:
 * GitHub Releases → açılış kontrolü → bildirim + diyalog (Güncelle / Ertele) → SHA-256 + imza → kur.
 * Kaynak: https://github.com/makaydestek/Makay-Wallpaper/releases
 */
class AppUpdateRepository(context: Context) {

    private val appContext = context.applicationContext
    private val integrity = ApkIntegrityVerifier(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val updateDir = File(appContext.cacheDir, "updates").also { it.mkdirs() }

    private val owner get() = BuildConfig.UPDATE_GITHUB_OWNER
    private val repo get() = BuildConfig.UPDATE_GITHUB_REPO
    private val apiLatest get() = "https://api.github.com/repos/$owner/$repo/releases/latest"

    fun shouldCheckAutomatically(minIntervalMs: Long = DEFAULT_CHECK_INTERVAL_MS): Boolean {
        val last = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        return System.currentTimeMillis() - last >= minIntervalMs
    }

    fun markCheckedNow() {
        prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()
    }

    fun checkForUpdate(force: Boolean = false): AvailableUpdate? {
        if (!force && !shouldCheckAutomatically()) return null
        cleanupStaleDownloads()
        val release = fetchLatestReleaseJson()
        markCheckedNow()
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
        val tag = release.optString("tag_name", "")
        val versionName = normalizeVersion(tag)
        if (versionName.isBlank()) return null
        if (compareVersions(versionName, BuildConfig.VERSION_NAME) <= 0) return null

        val assets = release.optJSONArray("assets") ?: return null
        var apkName = ""
        var apkUrl = ""
        var apkSize = 0L
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name", "")
            val url = a.optString("browser_download_url", "")
            if (!name.endsWith(".apk", true) || url.isBlank()) continue
            val preferred = name.startsWith("MakayWallpaper", true) ||
                name.startsWith("Makay-Wallpaper", true)
            if (apkUrl.isBlank() || preferred) {
                apkName = name
                apkUrl = url
                apkSize = a.optLong("size", 0L)
                if (preferred) break
            }
        }
        if (apkUrl.isBlank()) return null

        when (val urlCheck = integrity.assertTrustedDownloadUrl(apkUrl)) {
            is ApkIntegrityVerifier.Result.Failed -> error(urlCheck.message)
            ApkIntegrityVerifier.Result.Ok -> Unit
        }

        val expectedSha = normalizeUpdateSha(resolveExpectedSha256(release, apkName))
        // Yeni sürüm var ama özet yoksa "güncel" gibi sessizce geçme.
        if (expectedSha == null) {
            error(
                "Yeni sürüm $versionName bulundu fakat SHA-256 özeti okunamadı. " +
                    "Release’te .apk.sha256 asset’ini kontrol edin."
            )
        }

        return AvailableUpdate(
            tag = tag,
            versionName = versionName,
            apkUrl = apkUrl,
            apkName = apkName,
            // Cleaner ile aynı diyalog: release body gösterilmez.
            releaseNotes = "",
            htmlUrl = release.optString("html_url", "https://github.com/$owner/$repo/releases/latest"),
            expectedSha256 = expectedSha,
            expectedSizeBytes = apkSize.takeIf { it > 0 }
        )
    }

    private fun resolveExpectedSha256(release: JSONObject, apkName: String): String? {
        val assets = release.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name", "").lowercase()
            val url = a.optString("browser_download_url", "")
            if (url.isBlank()) continue
            if (!(name.endsWith(".sha256") || name == "sha256sums" || name == "checksums.txt")) {
                continue
            }
            if (!ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(url)) continue
            val text = runCatching { fetchText(url) }.getOrNull() ?: continue
            ApkIntegrityVerifier.parseSha256Fingerprint(text, apkName)?.let { return it }
        }
        return ApkIntegrityVerifier.parseSha256Fingerprint(
            release.optString("body", ""),
            apkName
        )
    }

    fun downloadApk(update: AvailableUpdate, onProgress: (Int) -> Unit = {}): File {
        when (val urlCheck = integrity.assertTrustedDownloadUrl(update.apkUrl)) {
            is ApkIntegrityVerifier.Result.Failed -> error(urlCheck.message)
            ApkIntegrityVerifier.Result.Ok -> Unit
        }

        updateDir.listFiles()?.forEach { runCatching { it.delete() } }
        val safeName = update.apkName
            .substringAfterLast('/')
            .ifBlank { "MakayWallpaper-update.apk" }
            .replace(Regex("""[^\w.\-]+"""), "_")
        val target = File(updateDir, safeName)

        try {
            val conn = openFollowingTrustedRedirects(
                rawUrl = update.apkUrl,
                connectTimeoutMs = 30_000,
                readTimeoutMs = 10 * 60_000,
                accept = "application/octet-stream,*/*"
            ) { target -> assertDownloadUrl(target) }
            try {
                check(conn.responseCode in 200..299) { "İndirme HTTP ${conn.responseCode}" }
                val total = conn.contentLengthLong.takeIf { it > 0 }
                    ?: update.expectedSizeBytes
                    ?: -1L
                check(total <= MAX_APK_DOWNLOAD_BYTES) { "APK boyutu izin verilen sınırı aştı" }
                var lastPct = -1
                val raw: InputStream = conn.inputStream
                val counted = object : FilterInputStream(raw) {
                    private var written = 0L
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        val n = super.read(b, off, len)
                        if (n > 0) {
                            written += n
                            if (written > MAX_APK_DOWNLOAD_BYTES) {
                                throw IOException("APK boyutu izin verilen sınırı aştı")
                            }
                            if (total > 0) {
                                val pct = ((written * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        return n
                    }
                }
                FileOutputStream(target).use { out -> counted.copyTo(out) }
            } finally {
                conn.disconnect()
            }
            onProgress(100)
            check(target.length() in 1..MAX_APK_DOWNLOAD_BYTES) {
                "İndirilen APK boyutu geçersiz"
            }

            when (
                val verified = integrity.verifyDownloadedApk(
                    apkFile = target,
                    expectedSha256 = update.expectedSha256,
                    expectedSizeBytes = update.expectedSizeBytes
                )
            ) {
                is ApkIntegrityVerifier.Result.Failed -> {
                    runCatching { target.delete() }
                    error(verified.message)
                }
                ApkIntegrityVerifier.Result.Ok -> return target
            }
        } catch (e: Exception) {
            runCatching { target.delete() }
            throw e
        }
    }

    fun canRequestInstall(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun unknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun showUpdateNotification(update: AvailableUpdate) {
        val nm = appContext.getSystemService<NotificationManager>() ?: return
        ensureChannel(nm)
        val open = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SHOW_UPDATE, true)
            putExtra(EXTRA_AUTO_DOWNLOAD, true)
            putExtra(EXTRA_UPDATE_TAG, update.tag)
        }
        val pending = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Yeni sürüm hazır")
            .setContentText("Makay Wallpaper ${update.versionName} — Dokunun, güncelleyin veya erteleyin")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
    }

    fun cancelUpdateNotification() {
        appContext.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Uygulama güncellemeleri",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Yeni Makay Wallpaper sürüm bildirimleri"
            }
        )
    }

    private fun fetchLatestReleaseJson(): JSONObject {
        val conn = (URL(apiLatest).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MakayWallpaper/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode == 404) error("Henüz GitHub Release yok")
            check(conn.responseCode in 200..299) { "GitHub API ${conn.responseCode}" }
            val body = String(readBounded(conn.inputStream, MAX_TEXT_BYTES, "GitHub API yanıtı"), Charsets.UTF_8)
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchText(url: String): String {
        assertDownloadUrl(url)
        val conn = openFollowingTrustedRedirects(
            rawUrl = url,
            connectTimeoutMs = 12_000,
            readTimeoutMs = 30_000,
            accept = "*/*"
        ) { target -> assertDownloadUrl(target) }
        try {
            check(conn.responseCode in 200..299) { "Hash HTTP ${conn.responseCode}" }
            return String(readBounded(conn.inputStream, MAX_TEXT_BYTES, "Hash dosyası"), Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun assertDownloadUrl(url: String) {
        when (val check = integrity.assertTrustedDownloadUrl(url)) {
            is ApkIntegrityVerifier.Result.Failed -> error(check.message)
            ApkIntegrityVerifier.Result.Ok -> Unit
        }
    }

    /** Yönlendirmeleri elle izler; her hedef HTTPS ve güvenilir GitHub alan adı olmalıdır. */
    private fun openFollowingTrustedRedirects(
        rawUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        accept: String,
        validateTarget: (String) -> Unit
    ): HttpURLConnection {
        var current = rawUrl
        validateTarget(current)
        var hops = 0
        while (true) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "MakayWallpaper/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", accept)
            }
            val code = try {
                conn.responseCode
            } catch (e: Exception) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399 && code != 304) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                check(!location.isNullOrBlank()) { "Yönlendirme adresi yok (HTTP $code)" }
                hops++
                check(hops <= MAX_REDIRECTS) { "Çok fazla yönlendirme" }
                val resolved = runCatching { URI(current).resolve(location.trim()).toString() }
                    .getOrNull() ?: error("Geçersiz yönlendirme adresi")
                check(ApkIntegrityVerifier.isTrustedRedirectUrl(resolved)) {
                    "Güvenilmeyen yönlendirme adresi"
                }
                validateTarget(resolved)
                current = resolved
                continue
            }
            return conn
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int, label: String): ByteArray {
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n <= 0) break
                check(out.size() + n <= maxBytes) { "$label izin verilen boyutu aştı" }
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun cleanupStaleDownloads() {
        val cutoff = System.currentTimeMillis() - STALE_DOWNLOAD_MS
        runCatching {
            updateDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        const val CHANNEL_ID = "app_updates"
        const val NOTIFICATION_ID = 46046
        const val EXTRA_SHOW_UPDATE = "show_app_update"
        const val EXTRA_AUTO_DOWNLOAD = "auto_download_update"
        const val EXTRA_UPDATE_TAG = "app_update_tag"
        private const val PREFS = "app_update"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val MAX_REDIRECTS = 5
        private const val MAX_TEXT_BYTES = 128 * 1024
        private const val STALE_DOWNLOAD_MS = 24L * 60L * 60L * 1000L
        const val MAX_APK_DOWNLOAD_BYTES = 300L * 1024L * 1024L

        fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V").trim()

        /** Geçerli 64 hex SHA-256; aksi halde null (güncelleme sunulmaz). */
        fun normalizeUpdateSha(raw: String?): String? =
            raw?.trim()?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

        fun compareVersions(a: String, b: String): Int {
            val pa = normalizeVersion(a).split('.', '-', '_').mapNotNull { it.toIntOrNull() }
            val pb = normalizeVersion(b).split('.', '-', '_').mapNotNull { it.toIntOrNull() }
            val n = maxOf(pa.size, pb.size)
            for (i in 0 until n) {
                val x = pa.getOrElse(i) { 0 }
                val y = pb.getOrElse(i) { 0 }
                if (x != y) return x.compareTo(y)
            }
            return 0
        }
    }
}
