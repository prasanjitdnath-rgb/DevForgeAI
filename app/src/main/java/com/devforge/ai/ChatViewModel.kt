package com.devforge.ai

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.arm.aichat.UnsupportedArchitectureException
import com.devforge.ai.data.ChatMessage
import com.devforge.ai.data.ChatStore
import com.devforge.ai.data.Conversation
import com.devforge.ai.data.MemoryLogic
import com.devforge.ai.data.MemoryProfile
import com.devforge.ai.data.ModelEntry
import com.devforge.ai.data.ModelStore
import com.devforge.ai.data.Prompts
import com.devforge.ai.data.ProjectStore
import com.devforge.ai.data.Role
import com.devforge.ai.data.Screen
import com.devforge.ai.data.Settings
import com.devforge.ai.data.SettingsStore
import com.devforge.ai.data.StackMode
import com.devforge.ai.data.Transfer
import com.devforge.ai.project.PlannedFile
import com.devforge.ai.project.ProjectLogic
import com.devforge.ai.project.ProjectStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class UiState(
    val screen: Screen = Screen.CHAT,
    val models: List<ModelEntry> = emptyList(),
    val loadedModel: String? = null,
    val loadingModel: Boolean = false,
    val generating: Boolean = false,
    val conversations: List<Conversation> = emptyList(),
    val current: Conversation,
    val settings: Settings = Settings(),
    val transfer: Transfer? = null,
    val error: String? = null,
    val notice: String? = null,
    val speed: String? = null,
    val ramTotal: Long = 0L,
    val ramFree: Long = 0L,
    val activeProfile: MemoryProfile? = null
) {
    val modelReady: Boolean get() = loadedModel != null && !loadingModel
}

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val modelStore = ModelStore(app)
    private val chatStore = ChatStore(app)
    private val projectStore = ProjectStore(app)
    private val prefs = SettingsStore(app)

    private val engine: InferenceEngine? = try {
        AiChat.getInferenceEngine(app)
    } catch (t: Throwable) {
        null
    }

    private val ids = AtomicLong(System.currentTimeMillis())
    private fun nextId(): Long = ids.incrementAndGet()

    private fun newConversation(mode: String) = Conversation(
        id = UUID.randomUUID().toString(),
        title = "New chat",
        mode = mode,
        updatedAt = System.currentTimeMillis(),
        messages = emptyList()
    )

    private val _ui = MutableStateFlow(
        UiState(current = newConversation(prefs.lastMode), settings = prefs.load())
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /** True when the model's context mirrors the visible conversation. */
    private var synced = false
    private var genJob: Job? = null
    private var transferJob: Job? = null

    private var started = false
    private var startError: String? = null

    init {
        // Crash-loop protection: if the app died while a model was loading, do not auto-load it again.
        var skipAutoLoad = false
        val marker = prefs.loadingMarker
        if (marker != null) {
            prefs.loadingMarker = null
            prefs.loadCrashes = prefs.loadCrashes + 1
            skipAutoLoad = true
            _ui.update {
                it.copy(
                    error = "The app closed while loading \"$marker\" (usually not enough memory). " +
                        "Auto-load was skipped and memory use was lowered. If it keeps happening, choose a smaller model."
                )
            }
        }
        refreshMemory()
        refreshModels()
        viewModelScope.launch(Dispatchers.IO) {
            val all = chatStore.loadAll()
            _ui.update { it.copy(conversations = all) }
        }
        watchEngineStart()
        val last = prefs.lastModel
        if (!skipAutoLoad && _ui.value.settings.autoLoadLastModel && last != null) {
            modelStore.list().firstOrNull { it.name == last }?.let { loadModel(it) }
        }
    }

    // ---------------------------------------------------------------- small state helpers

    fun navigate(screen: Screen) {
        if (screen != Screen.CHAT) refreshMemory()
        _ui.update { it.copy(screen = screen) }
    }

    fun dismissError() = _ui.update { it.copy(error = null) }

    fun dismissNotice() = _ui.update { it.copy(notice = null) }

    private fun setError(msg: String) = _ui.update { it.copy(error = msg) }

    private fun refreshModels() = _ui.update { it.copy(models = modelStore.list()) }

    private fun readMemory(): Pair<Long, Long> {
        val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem to info.availMem
    }

    fun refreshMemory() {
        val (total, free) = readMemory()
        _ui.update { it.copy(ramTotal = total, ramFree = free) }
    }

    fun updateSettings(s: Settings) {
        val old = _ui.value.settings
        if (s.customPrompt != old.customPrompt) synced = false
        prefs.save(s)
        _ui.update { it.copy(settings = s) }
    }

    // ---------------------------------------------------------------- engine start-up

    private suspend fun awaitStart(eng: InferenceEngine) {
        if (started) return
        val st = withTimeoutOrNull(30_000) {
            eng.state.first {
                it !is InferenceEngine.State.Uninitialized && it !is InferenceEngine.State.Initializing
            }
        } ?: throw IllegalStateException("The AI engine is still starting. Try again in a moment.")
        if (st is InferenceEngine.State.Error) {
            val e = st.exception
            val msg = "The AI engine failed to start: ${e.message ?: e.javaClass.simpleName}. " +
                "This app needs a 64-bit ARM phone with Android 12 or newer."
            startError = msg
            throw IllegalStateException(msg)
        }
        started = true
    }

    private fun watchEngineStart() {
        val eng = engine
        if (eng == null) {
            setError("The AI engine could not be created on this device.")
            return
        }
        viewModelScope.launch {
            try {
                awaitStart(eng)
            } catch (e: Exception) {
                startError?.let { setError(it) }
            }
        }
    }

    // ---------------------------------------------------------------- model lifecycle

    private suspend fun awaitEngineIdle(eng: InferenceEngine) {
        awaitStart(eng)
        val ready = withTimeoutOrNull(20_000) {
            eng.state.first {
                it is InferenceEngine.State.Initialized ||
                    it is InferenceEngine.State.ModelReady ||
                    it is InferenceEngine.State.Error
            }
        } ?: throw IllegalStateException("The AI engine is busy. Try again in a moment.")
        if (ready is InferenceEngine.State.ModelReady || ready is InferenceEngine.State.Error) {
            withContext(Dispatchers.IO) { eng.cleanUp() }
        }
    }

    fun loadModel(entry: ModelEntry) {
        val eng = engine
        if (eng == null) {
            setError("The AI engine could not start on this device (64-bit ARM, Android 12+ required).")
            return
        }
        val s = _ui.value
        if (s.generating || s.loadingModel) return
        viewModelScope.launch {
            _ui.update { it.copy(loadingModel = true, error = null, loadedModel = null, activeProfile = null) }
            try {
                awaitEngineIdle(eng)

                // choose memory settings for this phone + model
                val (total, _) = readMemory()
                val setting = MemoryProfile.from(_ui.value.settings.profile)
                val profile = MemoryLogic.resolve(setting, entry.sizeBytes, total, prefs.loadCrashes)
                eng.setRuntimeConfig(
                    profile.ctx, profile.batch, _ui.value.settings.threads, profile.kvQ8, profile.lowMem
                )

                prefs.loadingMarker = entry.name          // cleared again below; if we die, it stays set
                eng.loadModel(entry.path)
                prefs.loadingMarker = null
                prefs.loadCrashes = 0
                prefs.lastModel = entry.name
                synced = false
                _ui.update {
                    it.copy(
                        loadedModel = entry.name,
                        loadingModel = false,
                        activeProfile = profile,
                        screen = if (it.screen == Screen.MODELS) Screen.CHAT else it.screen
                    )
                }
            } catch (e: CancellationException) {
                prefs.loadingMarker = null
                throw e
            } catch (e: UnsupportedArchitectureException) {
                prefs.loadingMarker = null
                _ui.update {
                    it.copy(
                        loadedModel = null, loadingModel = false,
                        error = "This model is not supported, or the file is damaged. Try another GGUF model."
                    )
                }
            } catch (e: Throwable) {
                prefs.loadingMarker = null
                _ui.update {
                    it.copy(
                        loadedModel = null, loadingModel = false,
                        error = e.message ?: "Failed to load the model."
                    )
                }
            }
        }
    }

    fun reloadModel() {
        val name = _ui.value.loadedModel ?: return
        modelStore.list().firstOrNull { it.name == name }?.let { loadModel(it) }
    }

    fun unloadModel() {
        val eng = engine ?: return
        if (_ui.value.generating) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { eng.cleanUp() }
            } catch (e: Exception) {
                // ignore: already unloaded
            }
            synced = false
            _ui.update { it.copy(loadedModel = null, activeProfile = null) }
        }
    }

    fun deleteModel(entry: ModelEntry) {
        if (_ui.value.loadedModel == entry.name) {
            setError("Unload the model before deleting it.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            modelStore.delete(entry.name)
            refreshModels()
        }
    }

    // ---------------------------------------------------------------- import / download

    fun importModel(uri: Uri) {
        if (_ui.value.transfer != null) return
        transferJob = viewModelScope.launch {
            _ui.update { it.copy(transfer = Transfer("Importing model…", 0, -1), error = null) }
            try {
                modelStore.importFrom(uri) { done, total ->
                    _ui.update { s -> s.copy(transfer = Transfer("Importing model…", done, total)) }
                }
            } catch (e: CancellationException) {
                // cancelled by the user
            } catch (e: Exception) {
                setError(e.message ?: "Import failed.")
            } finally {
                _ui.update { it.copy(transfer = null) }
                refreshModels()
            }
        }
    }

    fun downloadModel(url: String, fileName: String? = null) {
        if (_ui.value.transfer != null) return
        val label = "Downloading " + (fileName ?: url.substringBefore('?').substringAfterLast('/'))
        transferJob = viewModelScope.launch {
            _ui.update { it.copy(transfer = Transfer(label, 0, -1), error = null) }
            try {
                modelStore.download(url, fileName) { done, total ->
                    _ui.update { s -> s.copy(transfer = Transfer(label, done, total)) }
                }
            } catch (e: CancellationException) {
                // cancelled: the partial file is kept so the download can resume
            } catch (e: Exception) {
                setError(e.message ?: "Download failed.")
            } finally {
                _ui.update { it.copy(transfer = null) }
                refreshModels()
            }
        }
    }

    fun cancelTransfer() {
        transferJob?.cancel()
    }

    // ---------------------------------------------------------------- conversations

    private fun persistCurrent() {
        val c = _ui.value.current
        if (c.messages.isEmpty()) return
        val saved = c.copy(updatedAt = System.currentTimeMillis())
        viewModelScope.launch(Dispatchers.IO) {
            chatStore.save(saved)
            val all = chatStore.loadAll()
            _ui.update { it.copy(conversations = all) }
        }
    }

    fun setMode(mode: StackMode) {
        if (_ui.value.generating) return
        prefs.lastMode = mode.id
        synced = false
        _ui.update { it.copy(current = it.current.copy(mode = mode.id)) }
    }

    fun newChat() {
        if (_ui.value.generating) return
        persistCurrent()
        val mode = _ui.value.current.mode
        synced = false
        _ui.update { it.copy(current = newConversation(mode), screen = Screen.CHAT, speed = null, error = null) }
    }

    fun openChat(c: Conversation) {
        if (_ui.value.generating) return
        if (c.id == _ui.value.current.id) return
        persistCurrent()
        synced = false
        _ui.update { it.copy(current = c, screen = Screen.CHAT, speed = null, error = null) }
    }

    fun deleteChat(id: String) {
        if (_ui.value.generating) return
        viewModelScope.launch(Dispatchers.IO) {
            chatStore.delete(id)
            val all = chatStore.loadAll()
            _ui.update { it.copy(conversations = all) }
        }
        if (_ui.value.current.id == id) {
            val mode = _ui.value.current.mode
            synced = false
            _ui.update { it.copy(current = newConversation(mode)) }
        }
    }

    fun clearAllChats() {
        if (_ui.value.generating) return
        viewModelScope.launch(Dispatchers.IO) { chatStore.deleteAll() }
        val mode = _ui.value.current.mode
        synced = false
        _ui.update { it.copy(conversations = emptyList(), current = newConversation(mode)) }
    }

    // ---------------------------------------------------------------- generation (chat)

    fun send(text: String) {
        val prompt = text.trim()
        val s = _ui.value
        val eng = engine
        if (prompt.isEmpty() || s.generating) return
        if (eng == null || !s.modelReady) {
            setError("Load a model first: open the menu and choose Models.")
            return
        }
        genJob = viewModelScope.launch { runGeneration(eng, prompt) }
    }

    fun stop() {
        genJob?.cancel()
    }

    private fun pushAssistant(id: Long, text: String) {
        _ui.update { st ->
            st.copy(
                current = st.current.copy(
                    messages = st.current.messages.map { if (it.id == id) it.copy(content = text) else it }
                )
            )
        }
    }

    private fun ctxSize(): Int = _ui.value.activeProfile?.ctx ?: 4096

    private fun failureState(eng: InferenceEngine): Boolean = eng.state.value is InferenceEngine.State.Error

    private suspend fun runGeneration(eng: InferenceEngine, prompt: String) {
        val settings = _ui.value.settings
        val conv = _ui.value.current
        val history = conv.messages
        val userMsg = ChatMessage(nextId(), Role.USER, prompt)
        val aiMsg = ChatMessage(nextId(), Role.ASSISTANT, "")
        val title = if (history.isEmpty()) {
            prompt.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(50) ?: "New chat"
        } else conv.title

        _ui.update {
            it.copy(
                current = conv.copy(title = title, messages = history + userMsg + aiMsg),
                generating = true, error = null, speed = null
            )
        }

        val out = StringBuilder()
        var failure: String? = null
        var cancelled = false
        var pieces = 0
        var firstAt = 0L

        try {
            eng.state.first { it is InferenceEngine.State.ModelReady }
            if (!synced) {
                if (!restoreContext(eng, conv.mode, settings, history)) {
                    throw IllegalStateException("Could not prepare the conversation context.")
                }
                synced = true
            }
            eng.configureSampling(settings.temperature, settings.topP, settings.topK)
            val predict = minOf(settings.maxTokens, (ctxSize() * 0.6).toInt()).coerceAtLeast(128)
            var lastPush = 0L
            eng.sendUserPrompt(prompt, predict).collect { piece ->
                if (pieces == 0) firstAt = SystemClock.elapsedRealtime()
                pieces++
                out.append(piece)
                val now = SystemClock.elapsedRealtime()
                if (now - lastPush >= 60) {
                    lastPush = now
                    pushAssistant(aiMsg.id, out.toString())
                }
            }
        } catch (e: CancellationException) {
            cancelled = true
        } catch (e: Throwable) {
            failure = e.message ?: "Generation failed."
        }

        withContext(NonCancellable) {
            val text = out.toString()
            synced = !cancelled && failure == null
            val now = System.currentTimeMillis()
            val elapsed = (SystemClock.elapsedRealtime() - firstAt) / 1000f
            val speed = if (pieces > 1 && elapsed > 0.2f) {
                String.format(Locale.US, "%.1f tok/s", (pieces - 1) / elapsed)
            } else null
            val engineBroken = failure != null && failureState(eng)

            _ui.update { st ->
                val msgs = if (text.isBlank()) {
                    st.current.messages.filterNot { it.id == aiMsg.id }
                } else {
                    st.current.messages.map { if (it.id == aiMsg.id) it.copy(content = text) else it }
                }
                st.copy(
                    current = st.current.copy(messages = msgs, updatedAt = now),
                    generating = false,
                    speed = speed,
                    loadedModel = if (engineBroken) null else st.loadedModel,
                    error = failure?.let {
                        if (engineBroken) "Generation failed: $it — please reload the model." else "Generation failed: $it"
                    }
                )
            }
            persistCurrent()
        }
    }

    /** Re-feeds the stored conversation to the model, trimming the oldest turns if needed. */
    private suspend fun restoreContext(
        eng: InferenceEngine,
        modeId: String,
        settings: Settings,
        history: List<ChatMessage>
    ): Boolean {
        val system = Prompts.system(StackMode.from(modeId), settings.customPrompt)
        val ctx = ctxSize()
        val reserve = minOf(settings.maxTokens, ctx / 3)
        val maxChars = ((ctx - 512 - reserve).coerceAtLeast(300)) * 3

        val marker = Regex("""\[\[zip:[^\]]+]]""")
        var msgs = history.filter { it.content.isNotBlank() }.map { it.copy(content = marker.replace(it.content, "").trim()) }
        var chars = system.length + msgs.sumOf { it.content.length }
        while (msgs.size > 1 && chars > maxChars) {
            chars -= msgs.first().content.length
            msgs = msgs.drop(1)
        }
        while (msgs.isNotEmpty() && msgs.first().role != Role.USER) msgs = msgs.drop(1)

        while (true) {
            val roles = ArrayList<String>()
            val contents = ArrayList<String>()
            roles.add(Role.SYSTEM.wire)
            contents.add(system)
            for (m in msgs) {
                roles.add(m.role.wire)
                contents.add(m.content)
            }
            if (eng.restoreConversation(roles, contents)) return true
            if (msgs.isEmpty()) return false
            msgs = msgs.drop(if (msgs.size >= 2) 2 else 1)
        }
    }

    // ---------------------------------------------------------------- project builder

    fun buildProject(description: String, stackId: String) {
        val s = _ui.value
        val eng = engine
        if (description.isBlank() || s.generating) return
        if (eng == null || !s.modelReady) {
            setError("Load a model first: open the menu and choose Models.")
            return
        }
        genJob = viewModelScope.launch {
            runProject(eng, description.trim(), ProjectStack.from(stackId))
        }
    }

    /** One isolated generation: fresh context with [system], then the [user] request. */
    private suspend fun generateText(
        eng: InferenceEngine,
        system: String,
        user: String,
        maxTokens: Int,
        onText: ((String) -> Unit)? = null
    ): String {
        eng.state.first { it is InferenceEngine.State.ModelReady }
        if (!eng.restoreConversation(listOf(Role.SYSTEM.wire), listOf(system))) {
            throw IllegalStateException("The memory profile is too small for this step. Choose Balanced or higher in Settings.")
        }
        val sb = StringBuilder()
        eng.sendUserPrompt(user, maxTokens).collect { piece ->
            sb.append(piece)
            onText?.invoke(sb.toString())
        }
        return sb.toString()
    }

    private suspend fun runProject(eng: InferenceEngine, description: String, stack: ProjectStack) {
        val settings = _ui.value.settings
        val conv = _ui.value.current
        val ctx = ctxSize()
        val spec = ProjectLogic.spec(description, stack)
        val scaffold = ProjectLogic.scaffold(spec)

        val userMsg = ChatMessage(nextId(), Role.USER, "🛠 Build project · ${stack.label}\n\n$description")
        val aiMsg = ChatMessage(nextId(), Role.ASSISTANT, "")
        val title = if (conv.messages.isEmpty()) "Project: ${spec.pascal}" else conv.title
        _ui.update {
            it.copy(
                current = conv.copy(title = title, messages = conv.messages + userMsg + aiMsg),
                generating = true, error = null, speed = null
            )
        }

        val done = LinkedHashMap<String, String>()
        var plan: List<PlannedFile> = emptyList()
        var failure: String? = null
        var cancelled = false
        val log = ArrayList<String>()

        fun progress(head: String, current: String? = null) {
            val lines = log.takeLast(12) + listOfNotNull(current)
            pushAssistant(aiMsg.id, head + "\n\n" + lines.joinToString("\n"))
        }

        try {
            eng.state.first { it is InferenceEngine.State.ModelReady }
            eng.configureSampling(minOf(settings.temperature, 0.3f), settings.topP, settings.topK)

            if (ctx < 2048) log.add("- ⚠ small memory profile ($ctx tokens): files may be cut short. Use Balanced or higher for projects.")
            progress("**Planning ${spec.slug}…**")

            val planText = generateText(
                eng, ProjectLogic.SYSTEM_PROMPT,
                ProjectLogic.planPrompt(spec, scaffold.keys, MAX_PROJECT_FILES), 400
            )
            plan = ProjectLogic.ensureEntry(
                ProjectLogic.parsePlan(planText, scaffold.keys, MAX_PROJECT_FILES, spec.slug),
                spec, scaffold.keys
            )
            if (plan.isEmpty()) {
                throw IllegalStateException(
                    "The model did not return a usable file list. Try a clearer description or a larger model."
                )
            }
            log.add("- ✓ plan: ${plan.size} files")

            val predict = minOf(maxOf(settings.maxTokens, 1024), (ctx * 0.55).toInt()).coerceAtLeast(256)
            val promptTokens = (ctx - 400 - predict).coerceAtLeast(0)
            val excerptChars = (promptTokens * 3 - 2000).coerceIn(0, 6000)

            plan.forEachIndexed { i, file ->
                val head = "**Building ${spec.slug}** · file ${i + 1} of ${plan.size}"
                progress(head, "- ⏳ ${file.path}")
                var lastUi = 0L
                val reply = generateText(
                    eng, ProjectLogic.SYSTEM_PROMPT,
                    ProjectLogic.filePrompt(spec, plan, scaffold.keys, file, done, excerptChars),
                    predict
                ) { text ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUi > 500) {
                        lastUi = now
                        progress(head, "- ⏳ ${file.path} · ${text.length} chars")
                    }
                }
                done[file.path] = ProjectLogic.extractCode(reply)
                log.add("- ✓ ${file.path}")
            }
        } catch (e: CancellationException) {
            cancelled = true
        } catch (e: Throwable) {
            failure = e.message ?: "Project build failed."
        }

        withContext(NonCancellable) {
            synced = false
            val files = LinkedHashMap<String, String>()
            files.putAll(scaffold)
            files.putAll(done)

            val finalText = if (done.isEmpty()) {
                "❌ Project build ${if (cancelled) "stopped" else "failed"}: ${failure ?: "no files were generated."}"
            } else {
                val zip = projectStore.saveZip(spec.slug, files)
                val tree = ProjectLogic.tree(spec.slug, files.keys)
                val status = when {
                    cancelled -> "⏹ Stopped early — ${done.size} of ${plan.size} files generated."
                    failure != null -> "⚠️ Finished with an error ($failure) — ${done.size} of ${plan.size} files generated."
                    else -> "✅ **Project ready: ${spec.pascal}** — ${files.size} files " +
                        "(${done.size} written by the AI + ${scaffold.size} boilerplate)."
                }
                "$status\n\n```text\n$tree\n```\n\nSave the ZIP, unzip it and follow README.md. " +
                    "Review the code before using it in production.\n\n[[zip:${zip.name}]]"
            }

            val engineBroken = failure != null && failureState(eng)
            val now = System.currentTimeMillis()
            _ui.update { st ->
                st.copy(
                    current = st.current.copy(
                        messages = st.current.messages.map { if (it.id == aiMsg.id) it.copy(content = finalText) else it },
                        updatedAt = now
                    ),
                    generating = false,
                    loadedModel = if (engineBroken) null else st.loadedModel,
                    error = if (engineBroken) "Project build failed: $failure — please reload the model." else null
                )
            }
            persistCurrent()
        }
    }

    // ---------------------------------------------------------------- project files

    fun projectFile(name: String): File = projectStore.file(name)

    fun saveZipToDownloads(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = projectStore.exportToDownloads(projectStore.file(name))
            _ui.update {
                if (ok) it.copy(notice = "Saved to Downloads/$name", error = null)
                else it.copy(error = "Could not save the ZIP to Downloads.")
            }
        }
    }

    companion object {
        private const val MAX_PROJECT_FILES = 14
    }
}
