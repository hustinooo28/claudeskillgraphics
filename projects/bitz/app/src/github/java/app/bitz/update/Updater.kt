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
 * Nothing about the user is sent: no ids, no data, no analytics.
 *
 * Installing happens inside Bitz: it downloads the APK to its private cache, checks the file against
 * the published SHA-256 and checks it's signed with the same key as the installed app, then hands
 * it to Android's own installer (the user confirms there). Android also refuses any APK not signed
 * with Bitz's key, so nothing here weakens its checks.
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
        /** [progress] 0..1, or -1 when the size isn't known. */
        data class Downloading(val release: Release, val progress: Float) : State
        data class Installing(val release: Release) : State
        /** Android needs the "install unknown apps" switch on for Bitz first. */
        data class NeedsPermission(val release: Release) : State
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

    /** Opens the APK link in the browser: the fallback if installing inside Bitz can't work. */
    fun openDownload(ctx: Context, r: Release) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Settings page where the user lets Bitz install its own updates. */
    fun openInstallPermission(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Downloads [r], checks it, and starts Android's installer. Every step that fails says why and
     * leaves the installed app as it was.
     */
    suspend fun install(ctx: Context, r: Release) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) { _state.value = State.NeedsPermission(r); return }
        _state.value = State.Downloading(r, 0f)
        val problem = withContext(Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(app.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val file = java.io.File(dir, "bitz-${r.version}.apk")
                download(r.apkUrl, file) { p -> _state.value = State.Downloading(r, p) }
                val expected = r.sha ?: r.shaUrl?.let { expectedSha(get(it).decodeToString()) }
                    ?: return@runCatching "This update has no checksum, so Bitz won't install it."
                if (!sha256(file).equals(expected, ignoreCase = true)) { file.delete(); return@runCatching "The download didn't match. Nothing was installed. Try again." }
                signatureProblem(app, file)?.let { file.delete(); return@runCatching it }
                _state.value = State.Installing(r)
                startInstall(app, file)
                null
            }.getOrElse { "Couldn't download the update. Check your connection and try again." }
        }
        if (problem != null) _state.value = State.Failed(problem, r)
    }

    /** Called by [InstallResult] when Android's installer finishes without installing. */
    internal fun installFailed(message: String) {
        val r = when (val s = _state.value) { is State.Installing -> s.release; is State.Downloading -> s.release; else -> null }
        _state.value = State.Failed(message, r)
    }

    private fun download(url: String, to: java.io.File, onProgress: (Float) -> Unit) {
        val c = open(url)
        try {
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
            val total = c.contentLengthLong
            var done = 0L; var last = 0L
            c.inputStream.use { input -> to.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (done - last > 256 * 1024) { last = done; onProgress(if (total > 0) done.toFloat() / total else -1f) }
                }
            } }
            onProgress(1f)
        } finally { c.disconnect() }
    }

    /** The hash in a `.sha256` file ("<hash>  bitz.apk", or just the hash). */
    internal fun expectedSha(text: String): String? =
        text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

    internal fun sha256(file: java.io.File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buf = ByteArray(64 * 1024); while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Null when [file] is Bitz, newer, and signed with the same key as this install; otherwise why not. */
    @Suppress("DEPRECATION")
    private fun signatureProblem(ctx: Context, file: java.io.File): String? {
        val pm = ctx.packageManager
        val flags = if (android.os.Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            else android.content.pm.PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: return "The download isn't a valid app. Nothing was installed."
        if (apk.packageName != ctx.packageName) return "That file isn't Bitz. Nothing was installed."
        val mine = pm.getPackageInfo(ctx.packageName, flags)
        fun certs(i: android.content.pm.PackageInfo): Set<String> {
            val sigs = if (android.os.Build.VERSION.SDK_INT >= 28) i.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
                else i.signatures
            return sigs.orEmpty().map { s -> java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
        }
        val theirs = certs(apk)
        if (theirs.isEmpty() || theirs.intersect(certs(mine)).isEmpty()) return "That update isn't signed by Bitz. Nothing was installed."
        val newCode = if (android.os.Build.VERSION.SDK_INT >= 28) apk.longVersionCode else apk.versionCode.toLong()
        val oldCode = if (android.os.Build.VERSION.SDK_INT >= 28) mine.longVersionCode else mine.versionCode.toLong()
        if (newCode <= oldCode) return "You already have this version."
        return null
    }

    /** Hands the checked APK to Android's installer; Android asks the user to confirm. */
    private fun startInstall(ctx: Context, file: java.io.File) {
        val installer = ctx.packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(ctx.packageName); setSize(file.length()) }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("bitz.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                (if (android.os.Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
            val pi = android.app.PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallResult::class.java).setPackage(ctx.packageName), flags)
            session.commit(pi.intentSender)
        }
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
