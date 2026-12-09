package app.bitz.assistant

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** The open model Bitzy can run on the phone (Apache 2.0), pinned to one file and its SHA-256. */
object AiModels {
    data class Model(
        val id: String, val name: String, val blurb: String, val file: String, val url: String,
        val sha256: String, val bytes: Long, val minRamGb: Int,
    ) {
        val sizeLabel: String get() = if (bytes >= 1_000_000_000) "%.1f GB".format(bytes / 1e9) else "${bytes / 1_000_000} MB"
    }

    val SMART = Model(
        "gemma4-e2b", "Gemma 4 E2B", "Google's open model (Apache 2.0). Needs a phone with 6 GB of memory or more.",
        "gemma-4-E2B-it.litertlm",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it.litertlm",
        "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c", 2_588_147_712, 6,
    )
    // A smaller model (Qwen3 0.6B) was tried and left out: it misread Taglish and reworded answers badly.
    val all = listOf(SMART)
    fun byId(id: String?): Model? = all.find { it.id == id }
}

/**
 * Bitzy's optional on-device language model (LiteRT-LM). Nothing here talks to a server except the
 * one-time model download the user asks for (from Hugging Face, over Android's download manager);
 * questions, answers and financial data never leave the phone.
 */
object LocalAi {
    sealed interface State {
        data object Off : State
        /** This phone can't run it (32-bit, or too little memory). */
        data class Unsupported(val why: String) : State
        data class Downloading(val model: AiModels.Model, val done: Long, val total: Long, val waitingForWifi: Boolean) : State
        data class Checking(val model: AiModels.Model) : State
        data class Ready(val model: AiModels.Model) : State
        data class Failed(val model: AiModels.Model, val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> get() = _state

    private const val PREFS = "bitzy_ai"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "models").apply { mkdirs() }
    fun fileFor(ctx: Context, m: AiModels.Model) = File(dir(ctx), m.file)
    private fun partFor(ctx: Context, m: AiModels.Model) = File(dir(ctx), m.file + ".part")

    /** LiteRT-LM runs on 64-bit ARM phones; Bitz ships its engine for those only. */
    fun abiSupported(): Boolean = Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }

    fun ramGb(ctx: Context): Double {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        return mi.totalMem / 1e9
    }

    /** Why [m] can't run here, or null if it can. */
    fun unsupportedReason(ctx: Context, m: AiModels.Model): String? = when {
        !abiSupported() -> "This phone runs 32-bit apps only, so it can't run Bitzy's AI. Bitzy still answers with its built-in engine."
        ramGb(ctx) < m.minRamGb * 0.88 -> "${m.name} needs about ${m.minRamGb} GB of memory; this phone has ${"%.0f".format(ramGb(ctx))} GB."
        else -> null
    }

    /** Works out where things stand (called when Settings or Bitzy opens, and while a download runs). */
    suspend fun refresh(ctx: Context, chosen: String?) = withContext(Dispatchers.IO) {
        val m = AiModels.byId(chosen) ?: run { _state.value = State.Off; return@withContext }
        if (_state.value.let { it is State.Checking && it.model == m }) return@withContext
        unsupportedReason(ctx, m)?.let { _state.value = State.Unsupported(it); return@withContext }
        if (fileFor(ctx, m).let { it.exists() && it.length() == m.bytes }) { _state.value = State.Ready(m); return@withContext }
        val id = prefs(ctx).getLong(m.id, -1L)
        if (id < 0) { if (_state.value !is State.Failed) _state.value = State.Off; return@withContext }
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) { prefs(ctx).edit().remove(m.id).apply(); _state.value = State.Failed(m, "The download was cancelled."); return@withContext }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    _state.value = State.Checking(m)
                    val part = partFor(ctx, m)
                    val ok = part.exists() && part.length() == m.bytes && sha256(part) == m.sha256
                    prefs(ctx).edit().remove(m.id).apply()
                    _state.value = if (ok && part.renameTo(fileFor(ctx, m))) State.Ready(m)
                    else { part.delete(); State.Failed(m, "The file didn't match. Nothing was installed; try again.") }
                }
                DownloadManager.STATUS_FAILED -> {
                    prefs(ctx).edit().remove(m.id).apply(); partFor(ctx, m).delete()
                    _state.value = State.Failed(m, if (reason == DownloadManager.ERROR_INSUFFICIENT_SPACE) "Not enough free space (needs ${m.sizeLabel})." else "The download stopped. Try again.")
                }
                else -> _state.value = State.Downloading(m, done, m.bytes,
                    waitingForWifi = status == DownloadManager.STATUS_PAUSED && reason == DownloadManager.PAUSED_QUEUED_FOR_WIFI)
            }
        }
    }

    /** Asks Android's download manager for the model. Its notification shows progress; it resumes by itself. */
    fun download(ctx: Context, m: AiModels.Model, mobileData: Boolean) {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        prefs(ctx).getLong(m.id, -1L).takeIf { it >= 0 }?.let { dm.remove(it) }
        partFor(ctx, m).delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Bitzy's AI (${m.name})")
            .setDescription("${m.sizeLabel}, runs on your phone")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(mobileData)
            .setAllowedOverRoaming(false)
            .setDestinationUri(Uri.fromFile(partFor(ctx, m)))
        prefs(ctx).edit().putLong(m.id, dm.enqueue(req)).apply()
        _state.value = State.Downloading(m, 0, m.bytes, waitingForWifi = false)
    }

    /** Stops a download, unloads the model and deletes its file. */
    fun remove(ctx: Context, m: AiModels.Model) {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        prefs(ctx).getLong(m.id, -1L).takeIf { it >= 0 }?.let { dm.remove(it) }
        prefs(ctx).edit().remove(m.id).apply()
        unload()
        partFor(ctx, m).delete(); fileFor(ctx, m).delete()
        File(ctx.cacheDir, "litertlm").deleteRecursively()
        _state.value = State.Off
    }

    // ---------- running it ----------

    private val lock = Mutex()
    private var engine: Engine? = null
    private var loaded: String? = null

    /** Loads the model (a few seconds, once). Null if it isn't downloaded or can't run here. */
    private fun engineFor(ctx: Context, m: AiModels.Model): Engine? {
        if (loaded == m.id) engine?.let { return it }
        unload()
        val f = fileFor(ctx, m)
        if (!f.exists() || unsupportedReason(ctx, m) != null) return null
        return try {
            Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
            val cache = File(ctx.cacheDir, "litertlm").apply { mkdirs() }
            Engine(EngineConfig(f.path, Backend.CPU(), null, null, null, null, cache.path)).also {
                it.initialize(); engine = it; loaded = m.id
            }
        } catch (t: Throwable) {
            _state.value = State.Failed(m, "Bitzy's AI couldn't start on this phone.")
            null
        }
    }

    /** Loads the model ahead of the first question, so it answers sooner. */
    suspend fun warmUp(ctx: Context, m: AiModels.Model) = withContext(Dispatchers.Default) { lock.withLock { engineFor(ctx, m) } }

    fun unload() {
        runCatching { engine?.close() }
        engine = null; loaded = null
    }

    /**
     * One question, one answer, no memory between calls. Greedy decoding (temperature 0) so the
     * same question gets the same answer. Null when the model isn't ready or something fails.
     */
    suspend fun ask(ctx: Context, m: AiModels.Model, system: String, user: String, maxTokens: Int): String? =
        withContext(Dispatchers.Default) {
            lock.withLock {
                val e = engineFor(ctx, m) ?: return@withLock null
                try {
                    e.createConversation(ConversationConfig(
                        systemInstruction = Contents.of(system),
                        samplerConfig = SamplerConfig(1, 1.0, 0.0, 1),
                        maxOutputToken = maxTokens,
                        thinkingConfig = ThinkingConfig(false, 0),
                    )).use { c ->
                        c.sendMessage(user).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
                    }
                } catch (t: Throwable) { null }
            }
        }

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins -> val buf = ByteArray(1 shl 20); while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
