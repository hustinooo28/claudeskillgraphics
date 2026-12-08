package app.bitz.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updates from GitHub Releases. This is the only code in Bitz that touches the network.
 *
 * It looks in two places on GitHub and takes the newest version it finds:
 * - `projects/bitz/release/latest.json` in the repo (on `main` and on the development branch);
 * - GitHub Releases tagged `bitz-v*`, published by the release workflow.
 * Nothing about the user is sent: no ids, no data, no analytics. It downloads `bitz.apk` and
 * checks it before Android's own installer takes over:
 * 1. its SHA-256 matches the published checksum;
 * 2. it is the same app (`app.bitz`), signed with the same key as the installed copy.
 * Android refuses an update signed with a different key anyway; check 2 gives a clear message
 * before that happens.
 */
object Updater {
    const val REPO = "hustinooo28/claudeskillgraphics"
    const val TAG_PREFIX = "bitz-v"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private const val API = "https://api.github.com/repos/$REPO/releases?per_page=30"
    private val MANIFESTS = listOf("main", "claude/inspiring-lovelace-ryimcq")
        .map { "https://raw.githubusercontent.com/$REPO/$it/projects/bitz/release/latest.json" }

    data class Release(val version: String, val notes: String, val apkUrl: String, val shaUrl: String?, val sha: String? = null)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Ready(val release: Release, val file: File) : State
        data class Failed(val message: String, val release: Release? = null) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    fun currentVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** At most every 12 hours when automatic; always when [manual]. */
    suspend fun check(ctx: Context, manual: Boolean) {
        val prefs = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("lastCheck", 0) < 12 * 3_600_000L) return
        val s = _state.value
        if (s is State.Downloading || s is State.Ready) return
        _state.value = State.Checking
        val result = withContext(Dispatchers.IO) { runCatching { latest() } }
        prefs.edit().putLong("lastCheck", now).apply()
        _state.value = result.fold(
            onSuccess = { r ->
                if (r != null && newer(r.version, currentVersion(ctx))) State.Available(r) else if (manual) State.UpToDate else State.Idle
            },
            onFailure = { if (manual) State.Failed("Couldn't reach GitHub. Check your connection and try again.") else State.Idle },
        )
    }

    private fun latest(): Release? {
        val found = MANIFESTS.mapNotNull { url -> runCatching { fromManifest(get(url).decodeToString()) }.getOrNull() } +
            runCatching { fromReleases(get(API).decodeToString()) }.getOrDefault(emptyList())
        if (found.isEmpty()) error("No update sources reachable")
        return found.maxWithOrNull { a, b -> compare(a.version, b.version) }
    }

    /** `{"version":"1.0.1","apk":"https://…/bitz.apk","sha256":"…","notes":"…"}` */
    internal fun fromManifest(body: String): Release? {
        val o = Json.parseToJsonElement(body).jsonObject
        val apk = o["apk"]?.jsonPrimitive?.content ?: return null
        if (!apk.startsWith("https://")) return null
        return Release(o["version"]?.jsonPrimitive?.content ?: return null, o["notes"]?.jsonPrimitive?.content.orEmpty(), apk, null,
            o["sha256"]?.jsonPrimitive?.content)
    }

    private fun fromReleases(body: String): List<Release> {
        return Json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val tag = o["tag_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            if (!tag.startsWith(TAG_PREFIX)) return@mapNotNull null
            if (o["draft"]?.jsonPrimitive?.booleanOrNull == true || o["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            val assets = o["assets"]?.jsonArray?.map { it.jsonObject } ?: emptyList()
            fun url(name: String) = assets.firstOrNull { it["name"]?.jsonPrimitive?.content == name }
                ?.get("browser_download_url")?.jsonPrimitive?.content
            val apk = url("bitz.apk") ?: return@mapNotNull null
            Release(tag.removePrefix(TAG_PREFIX), o["body"]?.jsonPrimitive?.content.orEmpty(), apk, url("bitz.apk.sha256"))
        }
    }

    suspend fun download(ctx: Context, r: Release) {
        _state.value = State.Downloading(r, 0f)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
                val file = File(dir, "bitz-${r.version}.apk")
                stream(r.apkUrl) { total, read -> _state.value = State.Downloading(r, if (total > 0) read.toFloat() / total else 0f) }
                    .let { bytes -> file.writeBytes(bytes) }
                (r.sha ?: r.shaUrl?.let { u -> get(u).decodeToString() })?.let { text ->
                    val expected = text.trim().split(Regex("\\s+")).first().lowercase()
                    val actual = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
                    check(expected == actual) { "The download didn't match its checksum. Try again." }
                }
                check(sameSigner(ctx, file)) { "This file isn't signed like your installed Bitz, so it can't update it." }
                file
            }
        }
        _state.value = result.fold(
            onSuccess = { State.Ready(r, it) },
            onFailure = { State.Failed(it.message?.takeIf { m -> m.endsWith(".") } ?: "Download failed. Try again.", r) },
        )
    }

    /** Hands the verified APK to Android's installer (asks for "install unknown apps" the first time). */
    fun install(ctx: Context, file: File) {
        val pm = ctx.packageManager
        if (Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openReleasesPage(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // ---------------------------------------------------------------- helpers

    @Suppress("DEPRECATION")
    private fun sameSigner(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        return if (Build.VERSION.SDK_INT >= 28) {
            val archive = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES) ?: return false
            if (archive.packageName != ctx.packageName) return false
            val theirs = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: return true
            val ours = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: return true
            theirs == ours
        } else {
            val archive = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES) ?: return false
            if (archive.packageName != ctx.packageName) return false
            val theirs = archive.signatures?.map { it.toCharsString() }?.toSet() ?: return true
            val ours = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures?.map { it.toCharsString() }?.toSet() ?: return true
            theirs == ours
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        require(url.startsWith("https://")) { "Updates only use HTTPS." }
        instanceFollowRedirects = true
        connectTimeout = 15_000; readTimeout = 30_000
        setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
        setRequestProperty("User-Agent", "Bitz-Updater")
    }

    private fun get(url: String): ByteArray = open(url).run {
        try { check(responseCode in 200..299) { "HTTP $responseCode" }; inputStream.use { it.readBytes() } } finally { disconnect() }
    }

    private fun stream(url: String, progress: (Long, Long) -> Unit): ByteArray = open(url).run {
        try {
            check(responseCode in 200..299) { "HTTP $responseCode" }
            val total = contentLengthLong
            val out = java.io.ByteArrayOutputStream()
            inputStream.use { input ->
                val buf = ByteArray(64 * 1024); var read = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); read += n; progress(total, read)
                }
            }
            out.toByteArray()
        } finally { disconnect() }
    }

    private fun parts(v: String) = v.split('.', '-').map { it.toIntOrNull() ?: 0 }
    fun compare(a: String, b: String): Int {
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }); if (c != 0) return c
        }
        return 0
    }
    fun newer(candidate: String, current: String) = compare(candidate, current) > 0
}
