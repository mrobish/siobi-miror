package id.mrobis.siobi.miror.update

import java.io.InputStream
import java.security.MessageDigest

/**
 * Representasi versi semantik X.Y.Z untuk membandingkan tag rilis GitHub (vX.Y.Z)
 * dengan versionName aplikasi.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemanticVersion> {

    init {
        require(major >= 0 && minor >= 0 && patch >= 0) {
            "Komponen versi tidak boleh negatif: $major.$minor.$patch"
        }
    }

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    fun format(withPrefixV: Boolean = false): String {
        val core = "$major.$minor.$patch"
        return if (withPrefixV) "v$core" else core
    }

    companion object {
        private val VERSION_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)$")

        /**
         * Mem-parse string versi berformat `X.Y.Z` atau `vX.Y.Z` (case-insensitive untuk prefiks `v`).
         * Mengembalikan null jika format tidak sesuai.
         */
        fun parse(raw: String?): SemanticVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val match = VERSION_REGEX.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            return SemanticVersion(major, minor, patch)
        }
    }
}

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String? = null
) {
    val hasValidSha256Digest: Boolean
        get() = ApkDigestVerifier.parseSha256Digest(digest) != null
}

sealed class DigestVerificationResult {
    data object Verified : DigestVerificationResult()
    data object NotProvided : DigestVerificationResult()
    data class Mismatch(val expectedHex: String, val actualHex: String) : DigestVerificationResult()
    data class InvalidFormat(val rawDigest: String) : DigestVerificationResult()
}

/**
 * Verifikasi murni sidik jari SHA-256 berkas APK unduhan terhadap field `digest`
 * pada aset rilis GitHub (format `sha256:<64-char-hex>`).
 */
object ApkDigestVerifier {

    private val SHA256_DIGEST_REGEX = Regex("^[sS][hH][aA]256:([0-9a-fA-F]{64})$")
    private val HEX_64_REGEX = Regex("^[0-9a-fA-F]{64}$")

    fun parseSha256Digest(rawDigest: String?): String? {
        val trimmed = rawDigest?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val match = SHA256_DIGEST_REGEX.matchEntire(trimmed) ?: return null
        return match.groupValues[1].lowercase()
    }

    fun verifySha256(
        expectedRawDigest: String?,
        actualSha256Hex: String
    ): DigestVerificationResult {
        val trimmedExpected = expectedRawDigest?.trim().orEmpty()
        if (trimmedExpected.isEmpty()) {
            return DigestVerificationResult.NotProvided
        }
        val expectedHex = parseSha256Digest(trimmedExpected)
            ?: return DigestVerificationResult.InvalidFormat(trimmedExpected)

        val normalizedActual = actualSha256Hex.trim().lowercase()
        if (!HEX_64_REGEX.matches(normalizedActual)) {
            return DigestVerificationResult.Mismatch(
                expectedHex = expectedHex,
                actualHex = normalizedActual
            )
        }

        return if (constantTimeEquals(expectedHex, normalizedActual)) {
            DigestVerificationResult.Verified
        } else {
            DigestVerificationResult.Mismatch(
                expectedHex = expectedHex,
                actualHex = normalizedActual
            )
        }
    }

    fun computeSha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return bytesToHex(md.digest(bytes))
    }

    fun computeSha256Hex(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            md.update(buffer, 0, read)
        }
        return bytesToHex(md.digest())
    }

    fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }
}

data class GithubReleaseInfo(
    val tagName: String,
    val version: SemanticVersion,
    val releaseName: String,
    val notes: String,
    val apkAsset: ReleaseApkAsset?,
    val isDraft: Boolean = false,
    val isPrerelease: Boolean = false,
    val publishedAt: String? = null
)

sealed class ReleaseParseResult {
    data class Success(val release: GithubReleaseInfo) : ReleaseParseResult()
    data class Invalid(val reason: String) : ReleaseParseResult()
}

sealed class UpdateEvaluation {
    data class UpdateAvailable(
        val release: GithubReleaseInfo,
        val apkAsset: ReleaseApkAsset,
        val notesSummary: String
    ) : UpdateEvaluation()

    data class UpToDate(
        val currentVersion: SemanticVersion,
        val latestVersion: SemanticVersion?
    ) : UpdateEvaluation()

    data class NoApkAsset(
        val release: GithubReleaseInfo
    ) : UpdateEvaluation()

    data class Error(
        val reason: String
    ) : UpdateEvaluation()
}

/**
 * Parser murni untuk respons JSON endpoint GitHub Releases `/releases/latest`.
 */
object GithubReleaseParser {

    fun parseLatestReleaseJson(jsonText: String): ReleaseParseResult {
        if (jsonText.isBlank()) {
            return ReleaseParseResult.Invalid("Respons rilis kosong.")
        }

        val parsed = try {
            MinimalJsonParser.parse(jsonText)
        } catch (e: IllegalArgumentException) {
            return ReleaseParseResult.Invalid("Format JSON rilis tidak valid: ${e.message}")
        }

        val root = parsed as? JsonValue.JsonObject
            ?: return ReleaseParseResult.Invalid("Respons rilis bukan objek JSON.")

        val tagName = root.stringOrNull("tag_name")?.trim().orEmpty()
        if (tagName.isEmpty()) {
            return ReleaseParseResult.Invalid("Tag rilis tidak ditemukan pada respons GitHub.")
        }

        val version = SemanticVersion.parse(tagName)
            ?: return ReleaseParseResult.Invalid("Format tag rilis tidak dikenali: $tagName")

        val releaseName = root.stringOrNull("name")?.trim().orEmpty().ifEmpty { tagName }
        val notes = root.stringOrNull("body")
            .orEmpty()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        val isDraft = root.booleanOrNull("draft") ?: false
        val isPrerelease = root.booleanOrNull("prerelease") ?: false
        val publishedAt = root.stringOrNull("published_at")?.trim()?.takeIf { it.isNotEmpty() }

        val apkAssets = root.arrayOrNull("assets")
            .orEmpty()
            .mapNotNull { item ->
                val obj = item as? JsonValue.JsonObject ?: return@mapNotNull null
                val name = obj.stringOrNull("name")?.trim().orEmpty()
                val downloadUrl = obj.stringOrNull("browser_download_url")?.trim().orEmpty()
                val size = (obj.longOrNull("size") ?: 0L).coerceAtLeast(0L)
                val digest = obj.stringOrNull("digest")?.trim()?.takeIf { it.isNotEmpty() }
                if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
                if (!isAllowedHttpsUrl(downloadUrl)) return@mapNotNull null
                ReleaseApkAsset(
                    name = name,
                    downloadUrl = downloadUrl,
                    sizeBytes = size,
                    digest = digest
                )
            }

        // Jika ada lebih dari satu APK, utamakan APK non-debug; jika hanya ada satu (atau semua debug), ambil yang pertama.
        val selectedApk = apkAssets.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
            ?: apkAssets.firstOrNull()

        return ReleaseParseResult.Success(
            GithubReleaseInfo(
                tagName = tagName,
                version = version,
                releaseName = releaseName,
                notes = notes,
                apkAsset = selectedApk,
                isDraft = isDraft,
                isPrerelease = isPrerelease,
                publishedAt = publishedAt
            )
        )
    }

    internal fun isAllowedHttpsUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val afterScheme = url.substring(8)
        return afterScheme.isNotBlank() && !afterScheme.contains(' ')
    }
}

/**
 * Logika murni evaluasi pembaruan aplikasi, ringkasan catatan rilis,
 * kebijakan interval cek otomatis (maksimal sekali sehari), dan sanitasi nama berkas APK.
 */
object AppUpdateChecker {

    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/mrobish/siobi-miror-releases/releases/latest"

    const val AUTO_CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L

    fun evaluateRelease(
        currentVersionName: String,
        release: GithubReleaseInfo
    ): UpdateEvaluation {
        val currentVersion = SemanticVersion.parse(currentVersionName)
            ?: return UpdateEvaluation.Error("Versi aplikasi saat ini tidak valid: $currentVersionName")

        if (release.isDraft || release.isPrerelease) {
            return UpdateEvaluation.UpToDate(
                currentVersion = currentVersion,
                latestVersion = null
            )
        }

        if (release.version <= currentVersion) {
            return UpdateEvaluation.UpToDate(
                currentVersion = currentVersion,
                latestVersion = release.version
            )
        }

        val apk = release.apkAsset ?: return UpdateEvaluation.NoApkAsset(release)

        return UpdateEvaluation.UpdateAvailable(
            release = release,
            apkAsset = apk,
            notesSummary = summarizeReleaseNotes(release.notes)
        )
    }

    fun summarizeReleaseNotes(
        rawNotes: String,
        maxLines: Int = 10,
        maxChars: Int = 600
    ): String {
        val normalized = rawNotes
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isEmpty()) {
            return "Tidak ada catatan rilis tambahan."
        }

        val cleanedLines = normalized
            .lineSequence()
            .map { line ->
                val trimmed = line.trim()
                when {
                    trimmed.startsWith("### ") -> trimmed.removePrefix("### ").trim()
                    trimmed.startsWith("## ") -> trimmed.removePrefix("## ").trim()
                    trimmed.startsWith("# ") -> trimmed.removePrefix("# ").trim()
                    trimmed.startsWith("- ") -> "• " + trimmed.removePrefix("- ").trim()
                    trimmed.startsWith("* ") -> "• " + trimmed.removePrefix("* ").trim()
                    else -> trimmed
                }
            }
            .filter { it.isNotEmpty() }
            .toList()

        if (cleanedLines.isEmpty()) {
            return "Tidak ada catatan rilis tambahan."
        }

        val limitedLines = cleanedLines.take(maxLines)
        var joined = limitedLines.joinToString("\n")
        val truncatedByLines = cleanedLines.size > maxLines

        if (joined.length > maxChars) {
            joined = joined.take(maxChars - 1).trimEnd() + "…"
        } else if (truncatedByLines) {
            joined = "$joined\n…"
        }
        return joined
    }

    fun shouldRunAutoCheck(
        lastCheckEpochMs: Long,
        nowEpochMs: Long,
        minIntervalMs: Long = AUTO_CHECK_INTERVAL_MS
    ): Boolean {
        if (lastCheckEpochMs <= 0L) return true
        if (nowEpochMs < lastCheckEpochMs) return true
        return (nowEpochMs - lastCheckEpochMs) >= minIntervalMs
    }

    fun sanitizeApkFileName(assetName: String, tagName: String): String {
        val base = assetName.substringAfterLast('/').substringAfterLast('\\').trim()
        val safeBase = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), ".")
            .trim('.')
        if (safeBase.endsWith(".apk", ignoreCase = true) && safeBase.length > 4) {
            return safeBase
        }
        val safeTag = tagName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "latest" }
        return "siobi-miror-$safeTag.apk"
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "Ukuran tidak diketahui"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(java.util.Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(java.util.Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
