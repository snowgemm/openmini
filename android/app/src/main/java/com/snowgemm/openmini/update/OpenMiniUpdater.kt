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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class UpdateChannel(val wireValue: String, val label: String) {
    STABLE("stable", "Stable"),
    NIGHTLY("nightly", "Nightly")
}

data class UpdateManifest(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val channel: UpdateChannel,
    val minSdk: Int,
    val apkAssetName: String,
    val sha256: String
)

data class UpdateAvailable(
    val tagName: String,
    val manifest: UpdateManifest,
    val releaseNotes: String,
    val downloadUrl: String,
    val assetSize: Long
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
            packageManager.getPackageInfo(appContext.packageName, 0).versionCode.toLong()
        }.getOrDefault(0L)

    suspend fun checkForUpdates(channel: UpdateChannel) {
        _state.value = UpdateUiState(
            isChecking = true,
            message = "Đang kiểm tra bản cập nhật ${channel.label}…"
        )
        try {
            val result = withContext(Dispatchers.IO) { findUpdate(channel) }
            _state.value = UpdateUiState(
                available = result,
                message = if (result == null) {
                    "Bạn đang dùng phiên bản mới nhất của kênh ${channel.label}, hoặc chưa có release phù hợp."
                } else {
                    "Có phiên bản ${result.manifest.versionName} mới."
                }
            )
        } catch (error: Exception) {
            _state.value = UpdateUiState(
                error = error.message ?: "Không thể kiểm tra cập nhật.",
                message = "Kiểm tra cập nhật thất bại."
            )
        }
    }

    private fun findUpdate(channel: UpdateChannel): UpdateAvailable? {
        val releases = JSONArray(
            readHttpsText("https://api.github.com/repos/snowgemm/openmini/releases?per_page=50")
        )
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft", false)) continue
            val prerelease = release.optBoolean("prerelease", false)
            if (channel == UpdateChannel.STABLE && prerelease) continue
            if (channel == UpdateChannel.NIGHTLY && !prerelease) continue

            val assets = release.optJSONArray("assets") ?: continue
            var metadataUrl: String? = null
            val assetUrls = mutableMapOf<String, Pair<String, Long>>()
            for (assetIndex in 0 until assets.length()) {
                val asset = assets.optJSONObject(assetIndex) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (name.isBlank() || !url.startsWith("https://github.com/")) continue
                assetUrls[name] = url to asset.optLong("size", 0L)
                if (name == UPDATE_MANIFEST_NAME) metadataUrl = url
            }
            val manifestUrl = metadataUrl ?: continue
            val json = JSONObject(readHttpsText(manifestUrl))
            val manifestChannel = runCatching {
                UpdateChannel.valueOf(json.optString("channel").uppercase())
            }.getOrNull() ?: continue
            if (manifestChannel != channel) continue

            val manifest = UpdateManifest(
                packageName = json.optString("packageName"),
                versionName = json.optString("versionName"),
                versionCode = json.optLong("versionCode", 0L),
                channel = manifestChannel,
                minSdk = json.optInt("minSdk", 26),
                apkAssetName = json.optString("apkAsset"),
                sha256 = json.optString("sha256").lowercase()
            )
            if (manifest.packageName != appContext.packageName) continue
            if (manifest.versionCode <= installedVersionCode) continue
            if (manifest.minSdk > Build.VERSION.SDK_INT) continue
            if (!manifest.sha256.matches(Regex("^[a-f0-9]{64}$"))) continue
            val apkAsset = assetUrls[manifest.apkAssetName] ?: continue
            return UpdateAvailable(
                tagName = release.optString("tag_name"),
                manifest = manifest,
                releaseNotes = release.optString("body").take(MAX_RELEASE_NOTES_LENGTH),
                downloadUrl = apkAsset.first,
                assetSize = apkAsset.second
            )
        }
        return null
    }

    suspend fun downloadUpdate() {
        val update = _state.value.available ?: return
        _state.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                downloadedApkPath = null,
                error = null,
                message = "Đang tải OpenMini ${update.manifest.versionName}…"
            )
        }
        try {
            val file = withContext(Dispatchers.IO) { downloadAndVerify(update) }
            _state.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedApkPath = file.absolutePath,
                    message = "Tải xong. APK đã được kiểm tra SHA-256."
                )
            }
        } catch (error: Exception) {
            _state.update {
                it.copy(
                    isDownloading = false,
                    error = error.message ?: "Tải cập nhật thất bại.",
                    message = "Không thể tải bản cập nhật."
                )
            }
        }
    }

    private fun downloadAndVerify(update: UpdateAvailable): File {
        val connection = openConnection(update.downloadUrl)
        val outputDirectory = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val target = File(outputDirectory, "OpenMini-${update.manifest.versionCode}.apk")
        val partial = File(outputDirectory, "${target.name}.part")
        try {
            connection.connect()
            require(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "GitHub trả về HTTP ${connection.responseCode} khi tải APK."
            }
            require(isAllowedAssetHost(connection.url.host)) {
                "Máy chủ tải xuống sau chuyển hướng không hợp lệ."
            }
            val contentLength = connection.contentLengthLong
            require(contentLength in 1..MAX_APK_SIZE_BYTES) {
                "Kích thước APK không hợp lệ hoặc vượt quá giới hạn 250 MB."
            }
            connection.inputStream.use { input ->
                partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_APK_SIZE_BYTES) { "APK vượt quá giới hạn 250 MB." }
                        output.write(buffer, 0, count)
                        _state.update {
                            it.copy(downloadProgress = (total.toFloat() / contentLength).coerceIn(0f, 1f))
                        }
                    }
                    require(total == contentLength) { "Tệp APK tải về không đầy đủ." }
                }
            }
            val actualDigest = sha256(partial)
            require(MessageDigest.isEqual(
                actualDigest.toByteArray(Charsets.US_ASCII),
                update.manifest.sha256.toByteArray(Charsets.US_ASCII)
            )) {
                "SHA-256 không khớp. APK tải về đã bị thay đổi hoặc bị lỗi."
            }
            if (target.exists()) target.delete()
            check(partial.renameTo(target)) { "Không thể lưu APK đã tải." }
            return target
        } catch (error: Exception) {
            partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    fun installDownloadedUpdate(): String {
        val current = _state.value
        val update = current.available ?: return "Không tìm thấy thông tin bản cập nhật."
        val apk = current.downloadedApkPath?.let(::File)
            ?: return "Bạn cần tải APK trước khi cài đặt."
        if (!apk.isFile) return "Không tìm thấy APK đã tải. Hãy tải lại bản cập nhật."

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(settingsIntent)
            return "Hãy cho phép OpenMini cài ứng dụng từ nguồn này, quay lại đây và nhấn Cài đặt."
        }

        verifyApkIdentity(apk, update.manifest)
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apk
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newUri(appContext.contentResolver, "OpenMini update", uri)
        }
        appContext.startActivity(installIntent)
        return "Đã mở trình cài đặt Android. Xác nhận cài đặt để hoàn tất cập nhật."
    }

    @Suppress("DEPRECATION")
    private fun verifyApkIdentity(apk: File, manifest: UpdateManifest) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installed = packageManager.getPackageInfo(appContext.packageName, flags)
        val archive = packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: error("APK không hợp lệ hoặc không thể đọc.")
        require(archive.packageName == manifest.packageName &&
            archive.packageName == appContext.packageName
        ) {
            "Package name trong APK không khớp với OpenMini."
        }
        require(archive.versionCode.toLong() == manifest.versionCode) {
            "Version code trong APK không khớp với manifest cập nhật."
        }
        val installedSigners = signerDigests(installed)
        val downloadedSigners = signerDigests(archive)
        require(installedSigners.isNotEmpty() && installedSigners == downloadedSigners) {
            "Chữ ký APK không khớp với ứng dụng đang cài. Bản cài đầu tiên cần dùng APK Release đã ký đúng khóa."
        }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        return signatures.map { signature -> sha256(signature.toByteArray()) }.toSet()
    }

    private fun readHttpsText(address: String): String {
        val connection = openConnection(address)
        return try {
            connection.connect()
            require(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "GitHub API trả về HTTP ${connection.responseCode}."
            }
            require(
                connection.url.protocol == "https" &&
                    (connection.url.host == "api.github.com" || isAllowedAssetHost(connection.url.host))
            ) {
                "Đích chuyển hướng không an toàn."
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(address: String): HttpURLConnection {
        val url = URL(address)
        require(url.protocol == "https") { "Chỉ chấp nhận kết nối HTTPS." }
        val host = url.host.lowercase()
        require(host == "api.github.com" || host == "github.com" || isAllowedAssetHost(host)) {
            "Máy chủ cập nhật không nằm trong danh sách cho phép."
        }
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "OpenMini-Android-Updater")
        }
    }

    private fun isAllowedAssetHost(host: String): Boolean =
        host == "github.com" || host.endsWith(".githubusercontent.com")

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte) }

    companion object {
        const val UPDATE_MANIFEST_NAME = "openmini-update.json"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_APK_SIZE_BYTES = 250L * 1024L * 1024L
        private const val MAX_RELEASE_NOTES_LENGTH = 4_000
    }
}
