package app.bitz.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates from GitHub Releases. This is the only code in Bitz that touches the network.
 *
 * It looks in two places on GitHub and takes the newest version it finds:
 * - `projects/bitz/release/latest.json` in the repo (on `main` and on the development branch);
 * - GitHub Releases tagged `bitz-v*`, published by the release workflow.
 * Nothing about the user is sent: no ids, no data, no analytics. The update itself is downloaded
 * by the browser and installed by Android, which refuses any APK not signed with Bitz's key.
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

    /**
     * Opens the APK link in the browser, which downloads it like the first install did.
     * Android only installs it over Bitz if it's signed with the same key, so a tampered file
     * can't replace the app. Bitz itself needs no install permission.
     */
    fun openDownload(ctx: Context, r: Release) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openReleasesPage(ctx: Context) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // ---------------------------------------------------------------- helpers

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
