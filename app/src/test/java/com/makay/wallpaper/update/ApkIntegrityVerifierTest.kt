package com.makay.wallpaper.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkIntegrityVerifierTest {

    @Test
    fun sha256Hex_bytes_matchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ApkIntegrityVerifier.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun trustedReleaseUrl_acceptsOfficialReleaseLinks() {
        assertTrue(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/makaydestek/Makay-Wallpaper/releases/download/v1.0.44/MakayWallpaper_v1.0.44.apk"
            )
        )
        assertTrue(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/1/2?X-Amz-Signature=abc"
            )
        )
    }

    @Test
    fun trustedReleaseUrl_rejectsUntrustedLinks() {
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "http://github.com/makaydestek/Makay-Wallpaper/releases/download/v1.0.44/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com.evil.com/makaydestek/Makay-Wallpaper/releases/download/v1/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/other/Makay-Wallpaper/releases/download/v1/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com/makaydestek/Makay-Wallpaper/releases/download/../../other/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://user@github.com/makaydestek/Makay-Wallpaper/releases/download/v1/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://github.com:8443/makaydestek/Makay-Wallpaper/releases/download/v1/a.apk"
            )
        )
        assertFalse(
            ApkIntegrityVerifier.isTrustedGitHubReleaseUrl(
                "https://evil.example.com/MakayWallpaper.apk"
            )
        )
    }

    @Test
    fun redirectUrl_allowsOnlyGitHubHostsOverHttps() {
        assertTrue(ApkIntegrityVerifier.isTrustedRedirectUrl("https://objects.githubusercontent.com/asset"))
        assertTrue(
            ApkIntegrityVerifier.isTrustedRedirectUrl(
                "https://github.com/makaydestek/Makay-Wallpaper/releases/download/v1/a.apk"
            )
        )
        assertFalse(ApkIntegrityVerifier.isTrustedRedirectUrl("http://objects.githubusercontent.com/asset"))
        assertFalse(ApkIntegrityVerifier.isTrustedRedirectUrl("https://evil.example.com/asset"))
    }

    @Test
    fun parseFingerprint_findsNamedOrSingleHash() {
        val hex = "a".repeat(64)
        assertEquals(hex, ApkIntegrityVerifier.parseSha256Fingerprint("$hex  MakayWallpaper_v1.apk"))
        assertNull(ApkIntegrityVerifier.parseSha256Fingerprint("no hash here"))
        assertEquals(
            "b".repeat(64),
            ApkIntegrityVerifier.parseSha256Fingerprint("SHA256: ${"b".repeat(64)}")
        )
    }

    @Test
    fun compareVersions_ordersByNumericParts() {
        assertTrue(AppUpdateRepository.compareVersions("1.0.44", "1.0.43") > 0)
        assertEquals(0, AppUpdateRepository.compareVersions("v1.0.43", "1.0.43"))
        assertTrue(AppUpdateRepository.compareVersions("1.0.9", "1.0.10") < 0)
    }

    @Test
    fun normalizeUpdateSha_acceptsOnly64HexChars() {
        assertEquals("a".repeat(64), AppUpdateRepository.normalizeUpdateSha("A".repeat(64)))
        assertNull(AppUpdateRepository.normalizeUpdateSha("abc"))
        assertNull(AppUpdateRepository.normalizeUpdateSha(null))
    }
}
