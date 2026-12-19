package com.snowgemm.openmini.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

enum class UpdateChannel(val tag: String, val wireValue: String, val label: String) {
    NIGHTLY("nightly", "nightly", "Nightly"),
    STABLE("stable", "stable", "Stable")
}

data class UpdateManifest(
    val channel: UpdateChannel,
    val versionName: String,
    val versionCode: Long,
    val commit: String,
    val abi: String,
    val apkAssetName: String,
    val sha256: String,
    val sizeBytes: Long,
    val downloadUrl: String
)

data class UpdateAvailable(
    val tagName: String,
    val manifest: UpdateManifest,
    val releaseNotes: String,
    val releasePageUrl: String
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val available: UpdateAvailable? = null,
    val downloadedApkPath: String? = null,
    val message: String = "",
    val error: String? = null
)

class OpenMiniUpdater(context: Context) {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    val installedVersionName: String
        get() = runCatching {
            packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: "unknown"
        }.getOrDefault("unknown")

    val installedVersionCode: Long
        get() = runCatching {
            val info = packageManager.getPackageInfo(appContext.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }.getOrDefault(0L)

    suspend fun checkForUpdates(channel: UpdateChannel) {
        _state.value = UpdateUiState(isChecking = true, message = "Đang kiểm tra bản cập nhật ${channel.label}…")
        try {
            val result = withContext(Dispatchers.IO) { findUpdate(channel) }
            _state.value = UpdateUiState(
                available = result,
                message = if (result == null) "Bạn đang dùng phiên bản mới nhất của kênh ${channel.label}."
                else "Có OpenMini ${result.manifest.versionName} mới."
            )
        } catch (error: Exception) {
            _state.value = UpdateUiState(
                error = error.message ?: "Không thể kiểm tra cập nhật.",
                message = "Kiểm tra cập nhật thất bại."
            )
        }
    }

    private fun findUpdate(channel: UpdateChannel): UpdateAvailable? {
        val release = JSONObject(readHttpsText(
            "https://api.github.com/repos/snowgemm/openmini/releases/tags/${channel.tag}"
        ))
        if (release.optString("tag_name") != channel.tag ||
            release.optBoolean("draft", true) ||
            release.optBoolean("prerelease") != (channel == UpdateChannel.NIGHTLY)
        ) throw IOException("GitHub trả về release không đúng kênh cập nhật.")

        val releasePage = release.optString("html_url")
        UpdateEndpointPolicy.requireReleasePage(releasePage, channel.tag)
        val assets = release.optJSONArray("assets") ?: throw IOException("Release chưa có danh sách tệp.")
        val manifestUrl = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == UPDATE_MANIFEST_NAME }
            ?.optString("browser_download_url")?.takeIf(String::isNotBlank)
            ?: throw IOException("Release ${channel.label} chưa công bố update manifest.")
        UpdateEndpointPolicy.requireReleaseAsset(manifestUrl, channel.tag, UPDATE_MANIFEST_NAME)

        val json = JSONObject(readHttpsText(manifestUrl))
        if (json.optInt("schemaVersion") != 1 || json.optString("channel") != channel.wireValue) {
            throw IOException("Update manifest không hợp lệ hoặc thuộc kênh khác.")
        }
        if (json.optString("packageName") != appContext.packageName) {
            throw IOException("Update manifest không thuộc ứng dụng OpenMini.")
        }
        val minSdk = json.optInt("minSdk", Int.MAX_VALUE)
        if (minSdk > Build.VERSION.SDK_INT) {
            throw IOException("Bản cập nhật yêu cầu Android API $minSdk trở lên.")
        }
        val versionName = json.optString("versionName")
        val versionCode = json.optLong("versionCode", -1L)
        val commit = json.optString("commit")
        if (!versionName.matches(VERSION_NAME_PATTERN) ||
            versionCode !in 1L..Int.MAX_VALUE.toLong() ||
            !commit.matches(COMMIT_PATTERN)
        ) throw IOException("Thông tin phiên bản trong manifest không hợp lệ.")
        if (versionCode <= installedVersionCode) return null

        val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
            ?: throw IOException("Thiết bị chưa được hỗ trợ bởi bản OpenMini này.")
        val asset = json.optJSONObject("assets")?.optJSONObject(abi)
            ?: throw IOException("Không có APK dành cho kiến trúc $abi.")
        val expectedName = "OpenMini-${channel.label}-$abi.apk"
        val fileName = asset.optString("file")
        val sha256 = asset.optString("sha256").lowercase(Locale.ROOT)
        val sizeBytes = asset.optLong("sizeBytes", -1L)
        val downloadUrl = asset.optString("url")
        UpdateEndpointPolicy.requireReleaseAsset(downloadUrl, channel.tag, expectedName)
        if (fileName != expectedName || !sha256.matches(SHA256_PATTERN) ||
            sizeBytes !in 1L..MAX_APK_SIZE_BYTES
        ) throw IOException("Thông tin APK trong manifest không hợp lệ.")

        return UpdateAvailable(
            tagName = channel.tag,
            manifest = UpdateManifest(
                channel, versionName, versionCode, commit, abi, fileName, sha256, sizeBytes, downloadUrl
            ),
            releaseNotes = release.optString("body").take(MAX_RELEASE_NOTES_LENGTH),
            releasePageUrl = releasePage
        )
    }

    suspend fun downloadUpdate() {
        val update = _state.value.available ?: return
        _state.update {
            it.copy(isDownloading = true, downloadProgress = 0f, downloadedApkPath = null,
                error = null, message = "Đang tải OpenMini ${update.manifest.versionName}…")
        }
        try {
            val file = withContext(Dispatchers.IO) {
                downloadAndVerify(update) { done, total ->
                    _state.update { state ->
                        state.copy(downloadProgress = (done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            _state.update {
                it.copy(isDownloading = false, downloadProgress = 1f,
                    downloadedApkPath = file.absolutePath, message = "Đã tải và xác minh APK thành công.")
            }
        } catch (error: Exception) {
            _state.update {
                it.copy(isDownloading = false, error = error.message ?: "Tải cập nhật thất bại.",
                    message = "Không thể tải bản cập nhật.")
            }
        }
    }

    private suspend fun downloadAndVerify(
        update: UpdateAvailable,
        onProgress: suspend (Long, Long) -> Unit
    ): File {
        val manifest = update.manifest
        val expectedName = "OpenMini-${manifest.channel.label}-${manifest.abi}.apk"
        if (manifest.apkAssetName != expectedName ||
            manifest.sizeBytes !in 1L..MAX_APK_SIZE_BYTES ||
            !manifest.sha256.matches(SHA256_PATTERN)
        ) throw IOException("Metadata tải xuống không hợp lệ.")
        UpdateEndpointPolicy.requireReleaseAsset(manifest.downloadUrl, manifest.channel.tag, expectedName)

        val directory = File(appContext.cacheDir, UPDATE_CACHE_DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Không thể chuẩn bị thư mục cập nhật.")
        val destination = File(directory, manifest.apkAssetName)
        val partial = File(directory, "${manifest.apkAssetName}.part")
        val connection = openConnection(manifest.downloadUrl)
        try {
            val contentLength = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            if (contentLength > 0L && contentLength != manifest.sizeBytes) {
                throw IOException("Kích thước APK không khớp manifest.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            var lastProgressAt = 0L
            connection.inputStream.use { input ->
                FileOutputStream(partial, false).use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        if (count.toLong() > manifest.sizeBytes - copied) {
                            throw IOException("APK tải xuống vượt quá kích thước đã khai báo.")
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        copied += count
                        val now = System.currentTimeMillis()
                        if (now - lastProgressAt >= PROGRESS_INTERVAL_MS || copied == manifest.sizeBytes) {
                            lastProgressAt = now
                            onProgress(copied, manifest.sizeBytes)
                        }
                    }
                    output.fd.sync()
                }
            }
            if (copied != manifest.sizeBytes) throw IOException("APK tải xuống chưa hoàn chỉnh.")
            if (!digest.digest().toHex().equals(manifest.sha256, ignoreCase = true)) {
                throw IOException("SHA-256 không khớp. APK đã bị thay đổi hoặc bị lỗi.")
            }
            if (destination.exists() && !destination.delete()) throw IOException("Không thể thay APK cập nhật cũ.")
            if (!partial.renameTo(destination)) {
                partial.copyTo(destination, overwrite = true)
                if (!partial.delete()) {
                    destination.delete()
                    throw IOException("Không thể hoàn tất lưu APK.")
                }
            }
            return destination
        } catch (failure: Exception) {
            partial.delete()
            throw failure
        } finally {
            connection.disconnect()
        }
    }

    fun installDownloadedUpdate(): String {
        val update = _state.value.available ?: return "Không tìm thấy thông tin bản cập nhật."
        val apk = _state.value.downloadedApkPath?.let(::File)
            ?: return "Bạn cần tải APK trước khi cài đặt."
        if (!apk.isFile) return "Không tìm thấy APK đã tải. Hãy tải lại."
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            appContext.startActivity(Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Hãy cho phép OpenMini cài ứng dụng từ nguồn này, sau đó quay lại và nhấn Cài đặt."
        }
        verifyApkIdentity(apk, update.manifest)
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", apk)
        appContext.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newUri(appContext.contentResolver, "OpenMini update", uri)
        })
        return "Đã mở Android Installer. Xác nhận cài đặt để hoàn tất."
    }

    @Suppress("DEPRECATION")
    private fun verifyApkIdentity(apk: File, manifest: UpdateManifest) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else PackageManager.GET_SIGNATURES
        val installed = packageManager.getPackageInfo(appContext.packageName, flags)
        val archive = packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: error("APK không hợp lệ hoặc không thể đọc.")
        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archive.longVersionCode
            else archive.versionCode.toLong()
        require(archive.packageName == appContext.packageName &&
            archive.packageName == "com.snowgemm.openmini" &&
            archiveCode == manifest.versionCode
        ) { "Package name hoặc version code trong APK không khớp manifest." }
        require(signerDigests(installed).isNotEmpty() &&
            signerDigests(installed) == signerDigests(archive)
        ) { "Chữ ký APK không khớp ứng dụng đang cài. Lần chuyển đầu tiên cần cài APK Release đúng khóa." }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners
            else info.signatures
        return signatures?.mapTo(LinkedHashSet()) { sha256(it.toByteArray()) }.orEmpty()
    }

    private fun readHttpsText(address: String): String {
        val connection = openConnection(address)
        return try {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val output = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (output.length + count > MAX_METADATA_CHARS) {
                        throw IOException("Update metadata vượt giới hạn kích thước.")
                    }
                    output.append(buffer, 0, count)
                }
                output.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(rawUrl: String): HttpURLConnection {
        var current = UpdateEndpointPolicy.requireTrustedHttps(rawUrl)
        for (redirect in 0..MAX_REDIRECTS) {
            val connection = (URL(current.toString()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "OpenMini-Android-Updater")
            }
            val status = try { connection.responseCode } catch (error: Exception) {
                connection.disconnect()
                throw error
            }
            if (status in REDIRECT_STATUS_CODES) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (redirect == MAX_REDIRECTS) throw IOException("GitHub chuyển hướng quá nhiều lần.")
                current = UpdateEndpointPolicy.resolveRedirect(current, location)
                continue
            }
            if (status !in 200..299) {
                connection.disconnect()
                throw IOException("GitHub trả về HTTP $status.")
            }
            return connection
        }
        throw IOException("GitHub chuyển hướng quá nhiều lần.")
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    companion object {
        const val UPDATE_MANIFEST_NAME = "OpenMini-Update.json"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val UPDATE_CACHE_DIRECTORY = "openmini-updates"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_APK_SIZE_BYTES = 256L * 1024L * 1024L
        private const val MAX_METADATA_CHARS = 1_000_000
        private const val MAX_RELEASE_NOTES_LENGTH = 64_000
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 150L
        private const val MAX_REDIRECTS = 5
        private val VERSION_NAME_PATTERN = Regex("^[0-9A-Za-z][0-9A-Za-z.+_-]{0,63}$")
        private val COMMIT_PATTERN = Regex("^[a-f0-9]{40}$")
        private val SHA256_PATTERN = Regex("^[a-f0-9]{64}$")
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
    }
}
