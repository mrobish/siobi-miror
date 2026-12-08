package id.mrobis.siobi.miror.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cek pembaruan dari repo rilis publik mrobis Studio di GitHub.
 * Tanpa token: endpoint rilis publik memang terbuka untuk dibaca.
 */
object AppUpdater {

    fun currentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        } catch (e: Exception) {
            "0.0.0"
        }
    }

    suspend fun checkForUpdate(context: Context): UpdateEvaluation = withContext(Dispatchers.IO) {
        val json = fetchText(AppUpdateChecker.LATEST_RELEASE_API_URL)
            ?: return@withContext UpdateEvaluation.Error(
                "Tidak bisa menghubungi GitHub. Periksa koneksi internet."
            )
        when (val parsed = GithubReleaseParser.parseLatestReleaseJson(json)) {
            is ReleaseParseResult.Invalid -> UpdateEvaluation.Error(parsed.reason)
            is ReleaseParseResult.Success ->
                AppUpdateChecker.evaluateRelease(currentVersionName(context), parsed.release)
        }
    }

    private fun fetchText(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "siobi-miror")
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    sealed class DownloadResult {
        data class Success(val file: File) : DownloadResult()
        data class Failure(val message: String) : DownloadResult()
    }

    suspend fun downloadApk(
        context: Context,
        evaluation: UpdateEvaluation.UpdateAvailable,
        onProgress: (Float) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val asset = evaluation.apkAsset
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val fileName = AppUpdateChecker.sanitizeApkFileName(asset.name, evaluation.release.tagName)
        val target = File(dir, fileName)
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(asset.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "siobi-miror")
            }
            if (connection.responseCode !in 200..299) {
                return@withContext DownloadResult.Failure(
                    "Unduhan gagal (HTTP ${connection.responseCode})."
                )
            }
            val total = if (asset.sizeBytes > 0) asset.sizeBytes else connection.contentLengthLong
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            withContext(Dispatchers.Main) {
                                onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }

            // Verifikasi sidik jari berkas terhadap digest aset GitHub bila tersedia.
            val actualHex = target.inputStream().use { ApkDigestVerifier.computeSha256Hex(it) }
            when (val verification = ApkDigestVerifier.verifySha256(asset.digest, actualHex)) {
                is DigestVerificationResult.Mismatch -> {
                    target.delete()
                    return@withContext DownloadResult.Failure(
                        "Berkas unduhan tidak cocok dengan sidik jari rilis resmi. Pemasangan dibatalkan."
                    )
                }
                is DigestVerificationResult.InvalidFormat -> {
                    target.delete()
                    return@withContext DownloadResult.Failure(
                        "Sidik jari rilis tidak dikenali. Pemasangan dibatalkan."
                    )
                }
                else -> Unit
            }

            DownloadResult.Success(target)
        } catch (e: Exception) {
            target.delete()
            DownloadResult.Failure("Unduhan gagal. Periksa koneksi internet lalu coba lagi.")
        } finally {
            connection?.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
