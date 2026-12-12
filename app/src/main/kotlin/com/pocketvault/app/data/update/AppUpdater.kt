package com.pocketvault.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pocketvault.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    val id: Long = 0L,
    val name: String = "",
    val url: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

data class AppUpdateInfo(
    val latestTag: String,
    val releaseName: String,
    val releaseNotes: String,
    val apkAssetName: String,
    val apkApiUrl: String,
    val apkBrowserUrl: String,
    val apkSizeBytes: Long,
    val isUpdateAvailable: Boolean,
)

/**
 * Checks GitHub Releases for newer PocketVault builds, downloads PocketVault.apk directly into
 * app cache, and launches Android's native Package Installer via FileProvider.
 * Supports both public repos and private repos (via an optional read-only GitHub token stored
 * encrypted inside SQLCipher).
 */
class AppUpdater(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun checkForUpdate(
        repoSlug: String = DEFAULT_REPO,
        githubToken: String? = null,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRepo = repoSlug.trim().removePrefix("https://github.com/").trim('/')
            val reqBuilder = Request.Builder()
                .url("https://api.github.com/repos/$cleanRepo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "PocketVault-Android")
            if (!githubToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${githubToken.trim()}")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 404) {
                    error("Release not found (404). If your GitHub repo is private, add a read-only GitHub token below.")
                }
                if (!resp.isSuccessful) {
                    error("GitHub check failed (HTTP ${resp.code})")
                }
                val release = json.decodeFromString<GitHubReleaseDto>(resp.body?.string().orEmpty())
                val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?: error("No APK asset attached to release ${release.tagName}")

                AppUpdateInfo(
                    latestTag = release.tagName,
                    releaseName = release.name.ifBlank { release.tagName },
                    releaseNotes = release.body,
                    apkAssetName = apkAsset.name,
                    apkApiUrl = apkAsset.url,
                    apkBrowserUrl = apkAsset.browserDownloadUrl,
                    apkSizeBytes = apkAsset.size,
                    isUpdateAvailable = isNewerVersion(release.tagName, currentVersion),
                )
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        updateInfo: AppUpdateInfo,
        githubToken: String? = null,
        onProgress: (Int) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val destFile = File(updatesDir, "PocketVault-update.apk")

            // For private repos, download via the GitHub Asset API URL with Accept: application/octet-stream
            val useApiAsset = !githubToken.isNullOrBlank() && updateInfo.apkApiUrl.isNotBlank()
            val reqBuilder = Request.Builder()
                .url(if (useApiAsset) updateInfo.apkApiUrl else updateInfo.apkBrowserUrl)
                .header("User-Agent", "PocketVault-Android")
            if (useApiAsset) {
                reqBuilder
                    .header("Authorization", "Bearer ${githubToken.trim()}")
                    .header("Accept", "application/octet-stream")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("APK download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("Empty APK response")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: updateInfo.apkSizeBytes
                var downloaded = 0L
                var lastPct = -1
                val buffer = ByteArray(16 * 1024)
                destFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            }

            require(destFile.length() > 100_000L) {
                "Downloaded APK is unexpectedly small (${destFile.length()} bytes)"
            }
            destFile
        }
    }

    fun launchInstallerOrPermissionSettings(activityContext: Context, apkFile: File): Boolean {
        if (!activityContext.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activityContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activityContext.startActivity(settingsIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            activityContext,
            "${activityContext.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activityContext.startActivity(intent)
        return true
    }

    companion object {
        const val DEFAULT_REPO = "hoffman259/PocketVault"

        fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
            if (remoteTag.equals("latest", ignoreCase = true)) return true
            val remoteParts = parseSemver(remoteTag)
            val currentParts = parseSemver(currentVersion)
            for (i in 0 until maxOf(remoteParts.size, currentParts.size)) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseSemver(raw: String): List<Int> =
            raw.trim().removePrefix("v").removePrefix("V")
                .substringBefore("-")
                .split(".")
                .mapNotNull { it.toIntOrNull() }
    }
}
