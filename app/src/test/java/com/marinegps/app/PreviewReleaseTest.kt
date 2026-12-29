package com.marinegps.app

import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PreviewReleaseTest {
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private fun release(code: Int = 37) = JSONObject()
        .put("name", "Marine GPS Preview 10")
        .put("tag_name", "preview-$code")
        .put("draft", false)
        .put("prerelease", true)
        .put("assets", JSONArray().put(JSONObject()
            .put("name", "MarineGPS-preview.apk")
            .put("state", "uploaded")
            .put("browser_download_url", "https://github.com/KhaledAhmed90/MarineGPS-Magellan/releases/download/preview-$code/MarineGPS-preview.apk")
            .put("size", 3)
            .put("digest", "sha256:$digest")))

    private fun feed(vararg items: JSONObject) = JSONArray(items.toList()).toString()

    @Test fun choosesHighestNewerCodeWithoutReofferingCurrentVersion() {
        val releases = feed(release(35), release(37), release(36))
        assertEquals(PreviewRelease(37, 10, 3, digest), latestPreview(releases, 36))
        assertNull(latestPreview(releases, 37))
        assertNull(latestPreview(releases, 38))
        assertNull(latestPreview("[]", 36))
    }

    @Test fun refusesOfficialDraftMalformedAndUnrelatedReleases() {
        val items = feed(release().put("draft", true), release().put("prerelease", false),
            release().put("tag_name", "v1.1"), release().put("tag_name", "preview-9999999999"),
            release().put("name", "Marine GPS"), JSONObject())
        assertNull(latestPreview(items, 36))
    }

    @Test fun refusesUnexpectedAssetWithoutHidingGoodReleases() {
        for ((key, value) in listOf("name" to "release.apk", "size" to -1, "size" to 100_000_000,
            "state" to "open", "digest" to "sha256:abc",
            "browser_download_url" to "https://github.com/other/project/MarineGPS-preview.apk")) {
            val bad = release(38)
            bad.getJSONArray("assets").getJSONObject(0).put(key, value)
            assertEquals(37, latestPreview(feed(bad, release()), 36)?.code)
        }
    }

    @Test fun permitsOnlyHttpsGitHubAssetHosts() {
        previewAssetRedirect("https://release-assets.githubusercontent.com/asset?token=abc")
        previewAssetRedirect("https://objects.githubusercontent.com/asset")
        for (url in listOf("http://objects.githubusercontent.com/a", "https://objects.githubusercontent.com.bad/a",
            "https://bad@objects.githubusercontent.com/a", "https://objects.githubusercontent.com:8080/a",
            "file:///tmp/test", "/local")) {
            assertTrue(runCatching { previewAssetRedirect(url) }.isFailure)
        }
    }

    @Test fun streamsTheExactDigestAndSizeAndRejectsCancellation() {
        val info = PreviewRelease(37, 10, 3, digest)
        val out = ByteArrayOutputStream()
        var percent = 0
        copyPreview("abc".byteInputStream(), out, info) { percent = it }
        assertEquals("abc", out.toString("UTF-8"))
        assertEquals(100, percent)
        for (data in listOf("abcd", "ab", "abd", "")) {
            assertTrue(runCatching { copyPreview(data.byteInputStream(), ByteArrayOutputStream(), info) {} }.isFailure)
        }
        assertTrue(runCatching { copyPreview("abc".byteInputStream(), out, info) { error("cancelled") } }.isFailure)
    }

    @Test fun checksApkIdentityVersionAndCertificateTogether() {
        assertTrue(compatiblePreview(36, 37, PREVIEW_APP, 37, PREVIEW_CERT))
        assertFalse(compatiblePreview(36, 37, "com.marinegps.app", 37, PREVIEW_CERT))
        assertFalse(compatiblePreview(36, 37, PREVIEW_APP, 38, PREVIEW_CERT))
        assertFalse(compatiblePreview(37, 37, PREVIEW_APP, 37, PREVIEW_CERT))
        assertFalse(compatiblePreview(36, 37, PREVIEW_APP, 37, null))
        assertFalse(compatiblePreview(36, 37, PREVIEW_APP, 37, "ff".repeat(32)))
    }
}
