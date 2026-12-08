package id.mrobis.siobi.miror.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class AppUpdateLogicTest {

    @Test
    fun semanticVersionParsesAndComparesCorrectly() {
        val v120 = SemanticVersion.parse("1.2.0")
        val v130 = SemanticVersion.parse("v1.3.0")
        val v131 = SemanticVersion.parse(" V1.3.1 ")
        val v200 = SemanticVersion.parse("v2.0.0")
        val v1100 = SemanticVersion.parse("v1.10.0")

        assertNotNull(v120)
        assertNotNull(v130)
        assertNotNull(v131)
        assertNotNull(v200)
        assertNotNull(v1100)

        assertTrue(v130!! > v120!!)
        assertTrue(v131!! > v130)
        assertTrue(v1100!! > v131)
        assertTrue(v200!! > v1100)
        assertEquals(0, v130.compareTo(SemanticVersion(1, 3, 0)))
        assertEquals("1.3.0", v130.format(withPrefixV = false))
        assertEquals("v1.3.0", v130.format(withPrefixV = true))

        assertNull(SemanticVersion.parse(null))
        assertNull(SemanticVersion.parse(""))
        assertNull(SemanticVersion.parse("v1.3"))
        assertNull(SemanticVersion.parse("v1.3.0-beta.1"))
        assertNull(SemanticVersion.parse("release-1.3.0"))
    }

    @Test
    fun parsesRealisticGithubReleaseJsonPrefersReleaseApkAndReadsDigest() {
        val sampleDigest = "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val json = """
            {
              "id": 198765432,
              "tag_name": "v1.4.0",
              "name": "siobi miror v1.4.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-10T08:00:00Z",
              "body": "## Perubahan Baru\r\n- Mode layar penuh immersive\r\n- Verifikasi SHA-256 otomatis untuk \"APK\" resmi\r\n* Perbaikan kecil",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/mrobish/siobi-miror-releases/releases/download/v1.4.0/SHA256SUMS.txt",
                  "digest": null
                },
                {
                  "name": "siobi-miror-v1.4.0-debug.apk",
                  "size": 14200000,
                  "browser_download_url": "https://github.com/mrobish/siobi-miror-releases/releases/download/v1.4.0/siobi-miror-v1.4.0-debug.apk",
                  "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                },
                {
                  "name": "siobi-miror-v1.4.0-release.apk",
                  "size": 9850000,
                  "browser_download_url": "https://github.com/mrobish/siobi-miror-releases/releases/download/v1.4.0/siobi-miror-v1.4.0-release.apk",
                  "digest": "$sampleDigest"
                }
              ]
            }
        """.trimIndent()

        val parsed = GithubReleaseParser.parseLatestReleaseJson(json)
        assertTrue(parsed is ReleaseParseResult.Success)
        val release = (parsed as ReleaseParseResult.Success).release

        assertEquals("v1.4.0", release.tagName)
        assertEquals(SemanticVersion(1, 4, 0), release.version)
        assertEquals("siobi miror v1.4.0", release.releaseName)
        assertFalse(release.isDraft)
        assertFalse(release.isPrerelease)
        assertEquals("2026-12-10T08:00:00Z", release.publishedAt)

        val apk = release.apkAsset
        assertNotNull(apk)
        assertEquals("siobi-miror-v1.4.0-release.apk", apk!!.name)
        assertEquals(9850000L, apk.sizeBytes)
        assertEquals(sampleDigest, apk.digest)
        assertTrue(apk.hasValidSha256Digest)

        val evaluation = AppUpdateChecker.evaluateRelease("1.3.0", release)
        assertTrue(evaluation is UpdateEvaluation.UpdateAvailable)
        val available = evaluation as UpdateEvaluation.UpdateAvailable
        assertTrue(available.notesSummary.contains("Perubahan Baru"))
        assertTrue(available.notesSummary.contains("• Mode layar penuh immersive"))
        assertTrue(available.notesSummary.contains("• Verifikasi SHA-256 otomatis untuk \"APK\" resmi"))
    }

    @Test
    fun fallsBackToSingleDebugApkWhenOnlyDebugExistsAndRejectsNonHttpsAsset() {
        val json = """
            {
              "tag_name": "v1.3.1",
              "name": "",
              "body": null,
              "assets": [
                {
                  "name": "siobi-miror-v1.3.1.apk",
                  "size": 8000000,
                  "browser_download_url": "http://insecure.example.com/siobi-miror.apk"
                },
                {
                  "name": "siobi-miror-v1.3.1-debug.apk",
                  "size": 12000000,
                  "browser_download_url": "https://github.com/mrobish/siobi-miror-releases/releases/download/v1.3.1/siobi-miror-v1.3.1-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = GithubReleaseParser.parseLatestReleaseJson(json) as ReleaseParseResult.Success
        assertEquals("v1.3.1", parsed.release.releaseName)
        assertNotNull(parsed.release.apkAsset)
        assertEquals("siobi-miror-v1.3.1-debug.apk", parsed.release.apkAsset!!.name)
        assertNull(parsed.release.apkAsset!!.digest)
        assertFalse(parsed.release.apkAsset!!.hasValidSha256Digest)
    }

    @Test
    fun handlesNoApkAssetUpToDateDraftPrereleaseAndInvalidJson() {
        val noApkJson = """
            {
              "tag_name": "v1.5.0",
              "body": "Catatan rilis",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 64,
                  "browser_download_url": "https://github.com/mrobish/siobi-miror-releases/releases/download/v1.5.0/checksums.txt"
                }
              ]
            }
        """.trimIndent()

        val noApkRelease = (GithubReleaseParser.parseLatestReleaseJson(noApkJson) as ReleaseParseResult.Success).release
        assertNull(noApkRelease.apkAsset)
        assertTrue(AppUpdateChecker.evaluateRelease("1.3.0", noApkRelease) is UpdateEvaluation.NoApkAsset)
        assertTrue(AppUpdateChecker.evaluateRelease("1.5.0", noApkRelease) is UpdateEvaluation.UpToDate)
        assertTrue(AppUpdateChecker.evaluateRelease("2.0.0", noApkRelease) is UpdateEvaluation.UpToDate)
        assertTrue(AppUpdateChecker.evaluateRelease("invalid", noApkRelease) is UpdateEvaluation.Error)

        val prerelease = noApkRelease.copy(isPrerelease = true)
        assertTrue(AppUpdateChecker.evaluateRelease("1.0.0", prerelease) is UpdateEvaluation.UpToDate)

        assertTrue(GithubReleaseParser.parseLatestReleaseJson("") is ReleaseParseResult.Invalid)
        assertTrue(GithubReleaseParser.parseLatestReleaseJson("{broken") is ReleaseParseResult.Invalid)
        assertTrue(GithubReleaseParser.parseLatestReleaseJson("[]") is ReleaseParseResult.Invalid)
        assertTrue(GithubReleaseParser.parseLatestReleaseJson("""{"name":"tanpa tag"}""") is ReleaseParseResult.Invalid)
        assertTrue(GithubReleaseParser.parseLatestReleaseJson("""{"tag_name":"beta-1"}""") is ReleaseParseResult.Invalid)
    }

    @Test
    fun autoCheckIntervalAndSanitizeAndFormatWorkAsExpected() {
        val dayMs = AppUpdateChecker.AUTO_CHECK_INTERVAL_MS
        assertTrue(AppUpdateChecker.shouldRunAutoCheck(0L, 1_000_000L))
        assertFalse(AppUpdateChecker.shouldRunAutoCheck(1_000_000L, 1_000_000L + dayMs - 1L))
        assertTrue(AppUpdateChecker.shouldRunAutoCheck(1_000_000L, 1_000_000L + dayMs))
        // Jam perangkat mundur -> izinkan cek
        assertTrue(AppUpdateChecker.shouldRunAutoCheck(5_000_000L, 1_000_000L))

        assertEquals(
            "siobi-miror-v1.3.0.apk",
            AppUpdateChecker.sanitizeApkFileName("../../siobi-miror-v1.3.0.apk", "v1.3.0")
        )
        assertEquals(
            "siobi-miror-v1.4.0.apk",
            AppUpdateChecker.sanitizeApkFileName("bad name.txt", "v1.4.0")
        )

        assertEquals("10.0 MB", AppUpdateChecker.formatByteSize(10L * 1024L * 1024L))
        assertEquals("512 KB", AppUpdateChecker.formatByteSize(512L * 1024L))
        assertEquals("Ukuran tidak diketahui", AppUpdateChecker.formatByteSize(0L))
    }

    @Test
    fun sha256DigestParsingComputationAndVerification() {
        // Vektor standar SHA-256: "" dan "abc"
        val emptyHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        val abcHash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

        assertEquals(emptyHash, ApkDigestVerifier.computeSha256Hex(ByteArray(0)))
        assertEquals(abcHash, ApkDigestVerifier.computeSha256Hex("abc".toByteArray(Charsets.UTF_8)))
        assertEquals(
            abcHash,
            ApkDigestVerifier.computeSha256Hex(ByteArrayInputStream("abc".toByteArray(Charsets.UTF_8)))
        )

        // Parsing case-insensitive dan whitespace
        assertEquals(abcHash, ApkDigestVerifier.parseSha256Digest("sha256:$abcHash"))
        assertEquals(abcHash, ApkDigestVerifier.parseSha256Digest("  SHA256:${abcHash.uppercase()}  "))
        assertNull(ApkDigestVerifier.parseSha256Digest(null))
        assertNull(ApkDigestVerifier.parseSha256Digest(""))
        assertNull(ApkDigestVerifier.parseSha256Digest("md5:d41d8cd98f00b204e9800998ecf8427e"))
        assertNull(ApkDigestVerifier.parseSha256Digest("sha256:1234"))
        assertNull(ApkDigestVerifier.parseSha256Digest("sha256:${"g".repeat(64)}"))

        // Verifikasi cocok (termasuk case-insensitive)
        assertEquals(
            DigestVerificationResult.Verified,
            ApkDigestVerifier.verifySha256("SHA256:${abcHash.uppercase()}", abcHash)
        )

        // Digest tidak disediakan -> NotProvided
        assertEquals(
            DigestVerificationResult.NotProvided,
            ApkDigestVerifier.verifySha256(null, abcHash)
        )
        assertEquals(
            DigestVerificationResult.NotProvided,
            ApkDigestVerifier.verifySha256("   ", abcHash)
        )

        // Digest tidak cocok -> Mismatch
        val alteredHash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ae"
        val mismatch = ApkDigestVerifier.verifySha256("sha256:$abcHash", alteredHash)
        assertTrue(mismatch is DigestVerificationResult.Mismatch)
        assertEquals(abcHash, (mismatch as DigestVerificationResult.Mismatch).expectedHex)
        assertEquals(alteredHash, mismatch.actualHex)

        // Format digest tidak valid -> InvalidFormat
        val invalid = ApkDigestVerifier.verifySha256("sha512:$abcHash", abcHash)
        assertTrue(invalid is DigestVerificationResult.InvalidFormat)
        assertEquals("sha512:$abcHash", (invalid as DigestVerificationResult.InvalidFormat).rawDigest)
    }
}
