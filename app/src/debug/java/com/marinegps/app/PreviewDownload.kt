package com.marinegps.app

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val FEED = "https://api.github.com/repos/$PREVIEW_REPO/releases?per_page=10"

private fun connection(url: URL) = (url.openConnection() as HttpsURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 8000
    readTimeout = 15000
    useCaches = false
    setRequestProperty("User-Agent", "MarineGPS-Preview")
    setRequestProperty("Accept-Encoding", "identity")
}

internal fun checkReleases(): PreviewRelease? {
    val request = connection(URL(FEED))
    try {
        request.setRequestProperty("Accept", "application/vnd.github+json")
        if (request.responseCode != 200) throw IOException()
        val bytes = ByteArrayOutputStream()
        request.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= 512 * 1024)
                bytes.write(buffer, 0, count)
            }
        }
        return latestPreview(bytes.toString("UTF-8"), BuildConfig.VERSION_CODE)
    } finally {
        request.disconnect()
    }
}

@Suppress("DEPRECATION")
private val signatureFlags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
    else PackageManager.GET_SIGNATURES

@Suppress("DEPRECATION")
private fun PackageInfo.signer(): String? {
    val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    val certificate = signers?.singleOrNull() ?: return null
    return MessageDigest.getInstance("SHA-256").digest(certificate.toByteArray()).asHex()
}

@Suppress("DEPRECATION")
internal fun Context.hasPreviewIdentity() = packageName == PREVIEW_APP &&
    packageManager.getPackageInfo(packageName, signatureFlags).signer() == PREVIEW_CERT

// The file is never shared before all checks succeed. The system installer verifies it again.
@Suppress("DEPRECATION")
internal suspend fun Context.downloadPreview(release: PreviewRelease, progress: (Int) -> Unit): File {
    val task = currentCoroutineContext()
    val dir = File(cacheDir, "preview-updates").apply { mkdirs() }
    val temp = File.createTempFile("download-", ".apk", cacheDir)
    var url = URL(release.url)
    try {
        for (attempt in 0..3) {
            task.ensureActive()
            val request = connection(url)
            try {
                when (request.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        url = previewAssetRedirect(requireNotNull(request.getHeaderField("Location"))).toURL()
                        continue
                    }
                    200 -> {
                        require(request.contentLengthLong.let { it == -1L || it == release.size })
                        request.inputStream.use { input ->
                            temp.outputStream().use { out ->
                                copyPreview(input, out, release) { task.ensureActive(); progress(it) }
                            }
                        }
                    }
                    else -> throw IOException()
                }
            } finally {
                request.disconnect()
            }
            task.ensureActive()
            val info = requireNotNull(packageManager.getPackageArchiveInfo(temp.path, signatureFlags))
            require(hasPreviewIdentity() && compatiblePreview(BuildConfig.VERSION_CODE,
                release.code, info.packageName, PackageInfoCompat.getLongVersionCode(info), info.signer()))
            val apk = File(dir, "preview-${release.code}.apk")
            check(temp.renameTo(apk))
            return apk
        }
        throw IOException()
    } finally {
        temp.delete()
    }
}
