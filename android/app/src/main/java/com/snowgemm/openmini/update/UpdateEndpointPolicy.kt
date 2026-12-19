package com.snowgemm.openmini.update

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

internal object UpdateEndpointPolicy {
    private val allowedHosts = setOf(
        "api.github.com", "github.com",
        "release-assets.githubusercontent.com", "objects.githubusercontent.com"
    )

    @Throws(IOException::class)
    fun requireTrustedHttps(rawUrl: String): URI {
        val uri = try { URI(rawUrl).normalize() } catch (failure: URISyntaxException) {
            throw IOException("URL cập nhật không hợp lệ.", failure)
        }
        val host = uri.host?.lowercase(Locale.ROOT)
            ?: throw IOException("URL cập nhật không có hostname hợp lệ.")
        if (!uri.isAbsolute || !uri.scheme.equals("https", true) || host !in allowedHosts ||
            uri.userInfo != null || uri.port !in listOf(-1, 443) || uri.fragment != null
        ) throw IOException("URL cập nhật không nằm trong danh sách HTTPS tin cậy.")
        return uri
    }

    @Throws(IOException::class)
    fun requireReleaseAsset(rawUrl: String, tag: String, fileName: String): URI {
        val uri = requireTrustedHttps(rawUrl)
        val expected = "/snowgemm/openmini/releases/download/$tag/$fileName"
        if (uri.host != "github.com" || uri.rawPath != expected || uri.rawQuery != null) {
            throw IOException("URL asset không khớp GitHub Release dự kiến.")
        }
        return uri
    }

    @Throws(IOException::class)
    fun requireReleasePage(rawUrl: String, tag: String): URI {
        val uri = requireTrustedHttps(rawUrl)
        val expected = "/snowgemm/openmini/releases/tag/$tag"
        if (uri.host != "github.com" || uri.rawPath != expected || uri.rawQuery != null) {
            throw IOException("Trang release không phải trang GitHub OpenMini chính thức.")
        }
        return uri
    }

    @Throws(IOException::class)
    fun resolveRedirect(current: URI, location: String?): URI {
        if (location.isNullOrBlank()) throw IOException("GitHub redirect thiếu địa chỉ đích.")
        val resolved = try { current.resolve(URI(location)).normalize() } catch (failure: URISyntaxException) {
            throw IOException("GitHub trả về redirect URL không hợp lệ.", failure)
        }
        return requireTrustedHttps(resolved.toString())
    }
}
