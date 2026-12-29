package com.marinegps.app

import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import org.json.JSONArray

internal const val PREVIEW_REPO = "KhaledAhmed90/MarineGPS-Magellan"
internal const val PREVIEW_APP = "com.marinegps.app.preview"
internal const val PREVIEW_CERT = "f820f5e7c127c471f556f46e81b4c7fb52c8865af89f61a26d8058aeecc1b8bd"
private const val MAX_APK_BYTES = 64L * 1024 * 1024
private val previewTag = Regex("preview-([1-9][0-9]{0,9})")
private val previewTitle = Regex("Marine GPS Preview ([1-9][0-9]{0,5})")
private val sha256 = Regex("sha256:[a-f0-9]{64}")

internal data class PreviewRelease(val code: Int, val number: Int, val size: Long, val hash: String) {
    val url get() = "https://github.com/$PREVIEW_REPO/releases/download/preview-$code/MarineGPS-preview.apk"
}

// Release order and display names are not Android version ordering.
internal fun latestPreview(json: String, installedCode: Int): PreviewRelease? {
    val releases = JSONArray(json)
    var newest: PreviewRelease? = null
    for (i in 0 until releases.length()) {
        val release = releases.optJSONObject(i) ?: continue
        if (release.opt("draft") != false || release.opt("prerelease") != true) continue
        val code = previewTag.matchEntire(release.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
        if (code <= (newest?.code ?: installedCode)) continue
        val number = previewTitle.matchEntire(release.optString("name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
        val assets = release.optJSONArray("assets") ?: continue
        for (j in 0 until assets.length()) {
            val asset = assets.optJSONObject(j) ?: continue
            if (asset.optString("name") != "MarineGPS-preview.apk" || asset.optString("state") != "uploaded") continue
            val size = asset.optLong("size", -1)
            val digest = asset.optString("digest")
            if (size !in 1..MAX_APK_BYTES || !sha256.matches(digest)) continue
            val candidate = PreviewRelease(code, number, size, digest.removePrefix("sha256:"))
            if (asset.optString("browser_download_url") == candidate.url) newest = candidate
        }
    }
    return newest
}

internal fun previewAssetRedirect(location: String): URI {
    val uri = URI(location)
    require(uri.scheme == "https" && uri.port in listOf(-1, 443) && uri.userInfo == null &&
        uri.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com"))
    return uri
}

internal fun ByteArray.asHex(): String = joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

internal fun copyPreview(
    input: InputStream, output: OutputStream, release: PreviewRelease, progress: (Int) -> Unit
) {
    require(release.size in 1..MAX_APK_BYTES)
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    var previous = -1
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        total += count
        require(total <= release.size)
        digest.update(buffer, 0, count)
        output.write(buffer, 0, count)
        val percent = (total * 100 / release.size).toInt()
        if (percent != previous) {
            progress(percent)
            previous = percent
        }
    }
    require(total == release.size && digest.digest().asHex() == release.hash)
}

internal fun compatiblePreview(
    installedCode: Int, expectedCode: Int, packageName: String, code: Long, signer: String?
): Boolean = packageName == PREVIEW_APP && code == expectedCode.toLong() &&
    expectedCode > installedCode && signer == PREVIEW_CERT
