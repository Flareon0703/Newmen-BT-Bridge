package com.newmen.btbridge.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import com.newmen.btbridge.BuildConfig
import com.newmen.btbridge.core.UpdateParser
import com.newmen.btbridge.core.UpdateRelease
import com.newmen.btbridge.data.DiagnosticsLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Checks the project's GitHub Releases for a newer version and downloads that
 * release's APK. No paid service and no account are needed.
 */
class UpdateManager(private val context: Context) {
    data class UpdateState(
        val checking: Boolean = false,
        val checked: Boolean = false,
        val release: UpdateRelease? = null,
        val updateAvailable: Boolean = false,
        val downloading: Boolean = false,
        val downloadedFile: String? = null,
        val message: String? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "update-check").apply { isDaemon = true }
    }

    /** Asks GitHub for the latest release and compares it with the installed version. */
    fun check() {
        if (_state.value.checking || _state.value.downloading) return
        _state.value = _state.value.copy(checking = true, error = null, message = "Checking GitHub Releases…")
        executor.execute {
            try {
                val json = httpGetText(RELEASES_LATEST_URL)
                val release = UpdateParser.parse(json)
                if (release == null) {
                    _state.value = _state.value.copy(
                        checking = false,
                        checked = true,
                        message = null,
                        error = "Could not read the latest release information."
                    )
                    return@execute
                }
                val newer = UpdateParser.isNewer(BuildConfig.VERSION_NAME, release.versionName)
                _state.value = _state.value.copy(
                    checking = false,
                    checked = true,
                    release = release,
                    updateAvailable = newer,
                    message = if (newer) {
                        "Version ${release.versionName} is available."
                    } else {
                        "No newer version. Installed: ${BuildConfig.VERSION_NAME}."
                    }
                )
                DiagnosticsLog.i(TAG, "Update check: latest ${release.versionName}, installed ${BuildConfig.VERSION_NAME}")
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    checking = false,
                    checked = true,
                    message = null,
                    error = "Update check failed (${e.javaClass.simpleName}). Check the internet connection."
                )
            }
        }
    }

    /** Downloads the release APK and opens Android's installer. */
    fun downloadAndInstall() {
        val current = _state.value
        if (current.downloading) return
        val release = current.release ?: return
        val url = release.apkUrl
        if (url.isNullOrBlank()) {
            _state.value = current.copy(error = "This release has no APK asset. Open the release page instead.")
            return
        }
        val existing = current.downloadedFile?.let { File(it) }
        if (existing != null && existing.isFile && existing.length() > 0L) {
            installApk(existing)
            return
        }
        _state.value = current.copy(downloading = true, error = null, message = "Downloading ${release.versionName}…")
        executor.execute {
            try {
                val dir = File(context.filesDir, "updates").apply { mkdirs() }
                val target = File(dir, "NewmenBTBridge-${release.versionName}.apk")
                val temp = File(dir, "download.tmp")
                httpDownload(url, temp)
                if (temp.length() < 10_000L) throw IllegalStateException("Download too small")
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                _state.value = _state.value.copy(
                    downloading = false,
                    downloadedFile = target.absolutePath,
                    message = "Downloaded ${release.versionName}. Continue in the Android installer."
                )
                installApk(target)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    downloading = false,
                    message = null,
                    error = "Download failed (${e.javaClass.simpleName}). Try again."
                )
            }
        }
    }

    /** Opens the GitHub release page in the browser. */
    fun openReleasePage() {
        val url = _state.value.release?.htmlUrl?.takeIf { it.isNotBlank() } ?: RELEASE_URL
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun installApk(file: File) {
        mainHandler.post {
            if (!context.packageManager.canRequestPackageInstalls()) {
                _state.value = _state.value.copy(
                    error = "Allow “Install unknown apps” for Newmen BT Bridge, then tap Download and install again."
                )
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                return@post
            }
            val uri = try {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = "Could not prepare the downloaded file for install.")
                return@post
            }
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(intent) }.onFailure {
                _state.value = _state.value.copy(error = "Could not open the Android installer.")
            }
        }
    }

    private fun httpGetText(url: String): String {
        val conn = open(url, "application/vnd.github+json")
        try {
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDownload(url: String, target: File) {
        val conn = open(url, "application/octet-stream")
        try {
            conn.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        var current = URL(url)
        for (attempt in 0 until MAX_REDIRECTS) {
            val conn = current.openConnection() as HttpURLConnection
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "NewmenBTBridge/${BuildConfig.VERSION_NAME}")
            conn.setRequestProperty("Accept", accept)
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Redirect without location")
                current = URL(current, location)
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            return conn
        }
        throw IllegalStateException("Too many redirects")
    }

    companion object {
        private const val TAG = "UpdateManager"
        const val REPO = "Flareon0703/Newmen-BT-Bridge"
        const val RELEASES_LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
        const val RELEASE_URL = "https://github.com/$REPO/releases/latest"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 6
    }
}
