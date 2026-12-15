package com.devforge.ai

import android.app.Application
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
import com.devforge.ai.data.ModelEntry
import com.devforge.ai.data.ModelStore
import com.devforge.ai.data.Prompts
import com.devforge.ai.data.Role
import com.devforge.ai.data.Screen
import com.devforge.ai.data.Settings
import com.devforge.ai.data.SettingsStore
import com.devforge.ai.data.StackMode
import com.devforge.ai.data.Transfer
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
    val speed: String? = null
) {
    val modelReady: Boolean get() = loadedModel != null && !loadingModel
}

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val modelStore = ModelStore(app)
    private val chatStore = ChatStore(app)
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

    init {
        refreshModels()
        viewModelScope.launch(Dispatchers.IO) {
            val all = chatStore.loadAll()
            _ui.update { it.copy(conversations = all) }
        }
        val last = prefs.lastModel
        if (_ui.value.settings.autoLoadLastModel && last != null) {
            modelStore.list().firstOrNull { it.name == last }?.let { loadModel(it) }
        }
    }

    // ---------------------------------------------------------------- navigation / small state

    fun navigate(screen: Screen) = _ui.update { it.copy(screen = screen) }

    fun dismissError() = _ui.update { it.copy(error = null) }

    private fun setError(msg: String) = _ui.update { it.copy(error = msg) }

    private fun refreshModels() = _ui.update { it.copy(models = modelStore.list()) }

    fun updateSettings(s: Settings) {
        val old = _ui.value.settings
        if (s.customPrompt != old.customPrompt) synced = false
        prefs.save(s)
        _ui.update { it.copy(settings = s) }
    }

    // ---------------------------------------------------------------- model lifecycle

    private suspend fun awaitEngineIdle(eng: InferenceEngine) {
        val ready = withTimeoutOrNull(20_000) {
            eng.state.first {
                it is InferenceEngine.State.Initialized ||
                    it is InferenceEngine.State.ModelReady ||
                    it is InferenceEngine.State.Error
            }
        } ?: throw IllegalStateException("The AI engine is still starting. Try again in a moment.")
        if (ready is InferenceEngine.State.ModelReady || ready is InferenceEngine.State.Error) {
            withContext(Dispatchers.IO) { eng.cleanUp() }
        }
    }

    fun loadModel(entry: ModelEntry) {
        val eng = engine
        if (eng == null) {
            setError("The AI engine could not start on this device (arm64 Android 12+ required).")
            return
        }
        val s = _ui.value
        if (s.generating || s.loadingModel) return
        viewModelScope.launch {
            _ui.update { it.copy(loadingModel = true, error = null) }
            try {
                awaitEngineIdle(eng)
                eng.loadModel(entry.path)
                synced = false
                prefs.lastModel = entry.name
                _ui.update {
                    it.copy(
                        loadedModel = entry.name,
                        loadingModel = false,
                        screen = if (it.screen == Screen.MODELS) Screen.CHAT else it.screen
                    )
                }
            } catch (e: UnsupportedArchitectureException) {
                _ui.update {
                    it.copy(
                        loadedModel = null, loadingModel = false,
                        error = "This model is not supported or the file is damaged."
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        loadedModel = null, loadingModel = false,
                        error = e.message ?: "Failed to load the model."
                    )
                }
            }
        }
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
            _ui.update { it.copy(loadedModel = null) }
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

    // ---------------------------------------------------------------- generation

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
            var lastPush = 0L
            eng.sendUserPrompt(prompt, settings.maxTokens).collect { piece ->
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
        } catch (e: Exception) {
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
                    loadedModel = if (failure != null) null else st.loadedModel,
                    error = failure?.let { "Generation failed: $it — please reload the model." }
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
        var msgs = history.filter { it.content.isNotBlank() }
        var chars = system.length + msgs.sumOf { it.content.length }
        while (msgs.size > 1 && chars > 18_000) {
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
}
