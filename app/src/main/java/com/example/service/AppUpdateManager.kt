package com.example.service

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class AppUpdateInfo(
    val versionName: String,
    val displayVersion: String,
    val releaseNotes: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

sealed interface DownloadUpdateResult {
    data class ReadyToInstall(val apkFile: File) : DownloadUpdateResult
    data class Failed(val message: String) : DownloadUpdateResult
    data object Cancelled : DownloadUpdateResult
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_APPS_PERMISSION,
    FAILED
}

object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/kalyanreddy777/co-driver/releases/latest"

    @Volatile
    private var activeDownloadId: Long = -1L

    suspend fun checkForUpdate(context: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Co-Driver-Android/${getInstalledVersionName(context)}")
            }

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Update check HTTP ${connection.responseCode}")
                return@withContext null
            }

            val bodyText = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(bodyText)

            if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) {
                return@withContext null
            }

            val tagName = json.optString("tag_name", "").trim()
            val releaseName = json.optString("name", "").trim()
            val rawVersion = tagName.ifBlank { releaseName }.removePrefix("v").removePrefix("V").trim()
            if (rawVersion.isBlank()) return@withContext null

            val currentVersion = getInstalledVersionName(context)
            if (!isNewerVersion(rawVersion, currentVersion)) {
                Log.d(TAG, "App up to date: installed=$currentVersion, latest=$rawVersion")
                return@withContext null
            }

            val assets = json.optJSONArray("assets") ?: return@withContext null
            val selectedAsset = selectBestApkAsset(assets) ?: return@withContext null

            val displayVersion = if (tagName.isNotBlank()) tagName else "v$rawVersion"
            val notes = summarizeReleaseNotes(json.optString("body", ""))

            AppUpdateInfo(
                versionName = rawVersion,
                displayVersion = displayVersion,
                releaseNotes = notes,
                apkAssetName = selectedAsset.name,
                apkDownloadUrl = selectedAsset.url,
                apkSizeBytes = selectedAsset.size
            )
        } catch (e: Exception) {
            Log.w(TAG, "Update check skipped: ${e.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun getInstalledVersionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME
        }
    }

    fun isNewerVersion(latestVersion: String, currentVersion: String): Boolean {
        val latest = parseVersionSegments(latestVersion)
        val current = parseVersionSegments(currentVersion)
        if (latest.isEmpty()) return false
        val maxLen = maxOf(latest.size, current.size)
        for (i in 0 until maxLen) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseVersionSegments(version: String): List<Int> {
        val cleaned = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return cleaned.split('.')
            .mapNotNull { segment ->
                segment.filter { it.isDigit() }.toIntOrNull()
            }
    }

    private data class ApkAssetCandidate(
        val name: String,
        val url: String,
        val size: Long,
        val score: Int
    )

    private fun selectBestApkAsset(assets: JSONArray): ApkAssetCandidate? {
        val candidates = mutableListOf<ApkAssetCandidate>()
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            val url = asset.optString("browser_download_url", "").trim()
            val size = asset.optLong("size", 0L)
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (!url.startsWith("https://", ignoreCase = true)) continue
            if (size <= 0L) continue

            val lower = name.lowercase()
            var score = 0
            if (BuildConfig.DEBUG && lower.contains("debug")) score += 20
            if (!BuildConfig.DEBUG && lower.contains("release")) score += 20
            if (lower.contains("co-driver") || lower.contains("copilot")) score += 10
            if (lower.contains("unsigned")) score -= 30
            candidates += ApkAssetCandidate(name = name, url = url, size = size, score = score)
        }
        return candidates.maxByOrNull { it.score }
    }

    private fun summarizeReleaseNotes(rawBody: String): String {
        val cleaned = rawBody
            .lineSequence()
            .map { it.trim().trimStart('#', '-', '*', ' ') }
            .filter { it.isNotBlank() }
            .take(5)
            .joinToString("\n")
            .trim()
        if (cleaned.isBlank()) return "Includes bug fixes and improvements."
        return if (cleaned.length > 260) cleaned.take(257).trimEnd() + "..." else cleaned
    }

    fun isDownloadActive(): Boolean = activeDownloadId != -1L

    fun cancelActiveDownload(context: Context) {
        val id = activeDownloadId
        if (id != -1L) {
            activeDownloadId = -1L
            try {
                val dm = context.getSystemService(DownloadManager::class.java)
                dm?.remove(id)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Float?) -> Unit
    ): DownloadUpdateResult = withContext(Dispatchers.IO) {
        if (activeDownloadId != -1L) {
            return@withContext DownloadUpdateResult.Failed("A download is already in progress.")
        }

        val dm = context.getSystemService(DownloadManager::class.java)
            ?: return@withContext DownloadUpdateResult.Failed("Download Manager is unavailable.")

        val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: return@withContext DownloadUpdateResult.Failed("Storage unavailable for download.")

        cleanupOldApks(downloadDir)

        val safeFileName = info.apkAssetName
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val destinationFile = File(downloadDir, safeFileName)
        if (destinationFile.exists()) destinationFile.delete()

        val request = try {
            DownloadManager.Request(Uri.parse(info.apkDownloadUrl)).apply {
                setTitle("Co-Driver ${info.displayVersion}")
                setDescription("Downloading app update")
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeFileName)
            }
        } catch (e: Exception) {
            return@withContext DownloadUpdateResult.Failed("Invalid download URL.")
        }

        val downloadId = try {
            dm.enqueue(request)
        } catch (e: Exception) {
            return@withContext DownloadUpdateResult.Failed("Could not start download: ${e.message}")
        }
        activeDownloadId = downloadId

        try {
            while (coroutineContext.isActive) {
                val query = DownloadManager.Query().setFilterById(downloadId)
                dm.query(query)?.use { cursor ->
                    if (!cursor.moveToFirst()) {
                        activeDownloadId = -1L
                        return@withContext DownloadUpdateResult.Cancelled
                    }
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                    val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else info.apkSizeBytes

                    when (status) {
                        DownloadManager.STATUS_PENDING -> onProgress(null)
                        DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> {
                            val effectiveTotal = if (total > 0L) total else info.apkSizeBytes
                            val pct = if (effectiveTotal > 0L) {
                                (downloaded.toFloat() / effectiveTotal.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            onProgress(pct)
                        }
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            activeDownloadId = -1L
                            onProgress(1f)
                            val validationError = validateDownloadedApk(context, destinationFile, info.apkSizeBytes)
                            if (validationError != null) {
                                destinationFile.delete()
                                return@withContext DownloadUpdateResult.Failed(validationError)
                            }
                            return@withContext DownloadUpdateResult.ReadyToInstall(destinationFile)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            activeDownloadId = -1L
                            destinationFile.delete()
                            return@withContext DownloadUpdateResult.Failed("Download failed. Check internet connection and try again.")
                        }
                    }
                } ?: run {
                    activeDownloadId = -1L
                    return@withContext DownloadUpdateResult.Failed("Download interrupted.")
                }
                delay(350L)
            }
            activeDownloadId = -1L
            DownloadUpdateResult.Cancelled
        } catch (e: Exception) {
            activeDownloadId = -1L
            DownloadUpdateResult.Failed("Download error: ${e.message ?: "unknown"}")
        }
    }

    private fun cleanupOldApks(dir: File) {
        try {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk", ignoreCase = true)) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun validateDownloadedApk(context: Context, apkFile: File, expectedSize: Long): String? {
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            return "Downloaded APK file is incomplete."
        }
        if (expectedSize > 0L && apkFile.length() != expectedSize) {
            return "Downloaded APK size mismatch (${apkFile.length()} vs $expectedSize bytes)."
        }

        val hasZipHeader = try {
            FileInputStream(apkFile).use { input ->
                val header = ByteArray(2)
                input.read(header) == 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
            }
        } catch (_: Exception) {
            false
        }
        if (!hasZipHeader) {
            return "Downloaded file is not a valid APK."
        }

        val archiveInfo = getArchiveInfo(context, apkFile)
            ?: return "Unable to verify downloaded APK package."

        if (archiveInfo.packageName != context.packageName) {
            return "Incompatible APK package (${archiveInfo.packageName})."
        }

        val installedCerts = getPackageSignerHashes(getInstalledInfo(context))
        val archiveCerts = getPackageSignerHashes(archiveInfo)
        if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() &&
            installedCerts.intersect(archiveCerts).isEmpty()
        ) {
            return "APK signing certificate does not match the installed app."
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun getArchiveInfo(context: Context, apkFile: File): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledInfo(context: Context): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getPackageSignerHashes(info: PackageInfo?): Set<String> {
        val signingInfo = info?.signingInfo ?: return emptySet()
        val signers = (if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }) ?: return emptySet()

        return signers.mapNotNull { sig ->
            try {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                null
            }
        }.toSet()
    }

    fun launchPackageInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED

        if (!context.packageManager.canRequestPackageInstalls()) {
            return try {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                InstallLaunchResult.NEEDS_UNKNOWN_APPS_PERMISSION
            } catch (e: Exception) {
                Log.w(TAG, "Failed to open install unknown apps settings: ${e.message}")
                InstallLaunchResult.FAILED
            }
        }

        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open package installer: ${e.message}")
            InstallLaunchResult.FAILED
        }
    }
}
