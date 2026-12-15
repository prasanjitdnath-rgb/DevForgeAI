package com.devforge.ai.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.devforge.ai.project.ProjectLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Manages .gguf model files stored privately inside the app. */
class ModelStore(private val context: Context) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }

    fun list(): List<ModelEntry> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { ModelEntry(it.name, it.absolutePath, it.length()) }
            ?: emptyList()

    fun exists(name: String): Boolean = File(dir, name).isFile

    fun delete(name: String): Boolean = File(dir, name).delete()

    /** Copy a .gguf picked with the system file picker into private storage. */
    suspend fun importFrom(uri: Uri, onProgress: (Long, Long) -> Unit): ModelEntry =
        withContext(Dispatchers.IO) {
            var name = "model.gguf"
            var size = -1L
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni) ?: name
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            require(name.endsWith(".gguf", ignoreCase = true)) { "Please choose a .gguf model file." }
            name = name.replace(Regex("[^A-Za-z0-9._-]"), "_")

            val part = File(dir, "$name.part")
            val target = File(dir, name)
            try {
                context.contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Cannot open the selected file." }
                    FileOutputStream(part).use { out ->
                        val buf = ByteArray(1 shl 20)
                        var done = 0L
                        var last = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - last > 250) {
                                last = now
                                onProgress(done, size)
                            }
                        }
                        onProgress(done, size)
                    }
                }
                verifyGguf(part)
                if (target.exists()) target.delete()
                check(part.renameTo(target)) { "Could not save the model file." }
            } catch (e: Throwable) {
                part.delete()
                throw e
            }
            ModelEntry(target.name, target.absolutePath, target.length())
        }

    /** Download a .gguf from a direct URL (resumable). */
    suspend fun download(
        url: String,
        fileName: String?,
        onProgress: (Long, Long) -> Unit
    ): ModelEntry = withContext(Dispatchers.IO) {
        val clean = url.trim()
        require(clean.startsWith("https://") || clean.startsWith("http://")) { "Enter a valid http(s) link." }
        var name = fileName ?: clean.substringBefore('?').substringAfterLast('/')
        name = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        require(name.endsWith(".gguf", ignoreCase = true)) { "The link must point to a .gguf file." }

        val part = File(dir, "$name.part")
        val target = File(dir, name)
        var conn: HttpURLConnection? = null
        try {
            val existing = if (part.exists()) part.length() else 0L
            conn = (URL(clean).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "DevForgeAI/1.0")
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = conn.responseCode
            require(code == 200 || code == 206) { "Server returned HTTP $code" }
            val resumed = code == 206 && existing > 0
            val startAt = if (resumed) existing else 0L
            val total = conn.contentLengthLong.let { if (it > 0) it + startAt else -1L }

            conn.inputStream.use { input ->
                FileOutputStream(part, resumed).use { out ->
                    val buf = ByteArray(1 shl 18)
                    var done = startAt
                    var last = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 250) {
                            last = now
                            onProgress(done, total)
                        }
                    }
                    onProgress(done, total)
                }
            }
            verifyGguf(part)
            if (target.exists()) target.delete()
            check(part.renameTo(target)) { "Could not save the model file." }
        } catch (e: Throwable) {
            // keep the .part file on cancel / network errors so the download can resume
            if (e is IllegalArgumentException && e.message?.contains("not a valid GGUF") == true) part.delete()
            throw e
        } finally {
            conn?.disconnect()
        }
        ModelEntry(target.name, target.absolutePath, target.length())
    }

    private fun verifyGguf(f: File) {
        val magic = ByteArray(4)
        FileInputStream(f).use { it.read(magic) }
        require(String(magic, Charsets.US_ASCII) == "GGUF") { "This file is not a valid GGUF model." }
    }
}

/** Conversations are stored as small JSON files inside the app. */
class ChatStore(context: Context) {
    private val dir = File(context.filesDir, "chats").apply { mkdirs() }

    fun loadAll(): List<Conversation> =
        dir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { runCatching { parse(JSONObject(it.readText())) }.getOrNull() }
            ?.sortedByDescending { it.updatedAt }
            ?: emptyList()

    fun save(c: Conversation) {
        val msgs = JSONArray()
        c.messages.forEach {
            msgs.put(JSONObject().put("id", it.id).put("role", it.role.wire).put("content", it.content))
        }
        val o = JSONObject()
            .put("id", c.id).put("title", c.title).put("mode", c.mode)
            .put("updatedAt", c.updatedAt).put("messages", msgs)
        File(dir, "${c.id}.json").writeText(o.toString())
    }

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun parse(o: JSONObject): Conversation {
        val arr = o.getJSONArray("messages")
        val list = ArrayList<ChatMessage>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            list.add(ChatMessage(m.getLong("id"), Role.from(m.getString("role")), m.getString("content")))
        }
        return Conversation(
            o.getString("id"), o.optString("title", "Chat"), o.optString("mode", "general"),
            o.optLong("updatedAt", 0L), list
        )
    }
}

class SettingsStore(context: Context) {
    private val sp = context.getSharedPreferences("devforge_prefs", Context.MODE_PRIVATE)

    fun load() = Settings(
        temperature = sp.getFloat("temp", 0.2f),
        topP = sp.getFloat("top_p", 0.9f),
        topK = sp.getInt("top_k", 40),
        maxTokens = sp.getInt("max_tokens", 2048),
        customPrompt = sp.getString("custom_prompt", "") ?: "",
        autoLoadLastModel = sp.getBoolean("auto_load", true),
        profile = sp.getString("profile", "auto") ?: "auto",
        threads = sp.getInt("threads", 0)
    )

    fun save(s: Settings) {
        sp.edit()
            .putFloat("temp", s.temperature).putFloat("top_p", s.topP)
            .putInt("top_k", s.topK).putInt("max_tokens", s.maxTokens)
            .putString("custom_prompt", s.customPrompt).putBoolean("auto_load", s.autoLoadLastModel)
            .putString("profile", s.profile).putInt("threads", s.threads)
            .apply()
    }

    var lastModel: String?
        get() = sp.getString("last_model", null)
        set(v) { sp.edit().putString("last_model", v).apply() }

    /** Set (synchronously) right before a native model load and cleared after it: detects crashes during loading. */
    var loadingMarker: String?
        get() = sp.getString("loading_marker", null)
        set(v) { sp.edit().putString("loading_marker", v).commit() }

    /** Number of times loading a model killed the app (lowers memory use automatically). */
    var loadCrashes: Int
        get() = sp.getInt("load_crashes", 0)
        set(v) { sp.edit().putInt("load_crashes", v).commit() }

    var lastMode: String
        get() = sp.getString("last_mode", "general") ?: "general"
        set(v) { sp.edit().putString("last_mode", v).apply() }
}

/** Generated project ZIP files. */
class ProjectStore(private val context: Context) {
    private val dir = File(context.filesDir, "projects").apply { mkdirs() }

    fun file(name: String): File = File(dir, File(name).name)

    suspend fun saveZip(root: String, files: Map<String, String>): File = withContext(Dispatchers.IO) {
        val f = File(dir, "$root-${System.currentTimeMillis() / 1000}.zip")
        FileOutputStream(f).use { ProjectLogic.writeZip(root, files, it) }
        f
    }

    /** Copies the ZIP into the public Downloads folder (no storage permission needed on Android 10+). */
    fun exportToDownloads(zip: File): Boolean {
        if (!zip.exists()) return false
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, zip.name)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out -> FileInputStream(zip).use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }
}
