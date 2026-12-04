package dev.pi.hub

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

data class UiState(
    val configured: Boolean = false,
    val checking: Boolean = false,
    val serverOk: Boolean = false,
    val sessions: List<SessionItem> = emptyList(),
    val sessionsLoading: Boolean = false,
    val currentId: String? = null,
    val currentTitle: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val streaming: Boolean = false,
    val statusText: String? = null,
    val error: String? = null,
    val loadingHistory: Boolean = false,
    val thinking: Boolean = false,
    val showSettings: Boolean = false,
    val baseUrl: String = "",
    val token: String = "",
    val cwd: String = "",
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val _state = MutableStateFlow(
        UiState(
            configured = prefs.hasConfig(),
            baseUrl = prefs.baseUrl,
            token = prefs.token,
            cwd = prefs.cwd,
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var api: HubApi? = null
    private var sseJob: Job? = null
    private var sseReady = CompletableDeferred<Unit>()
    private var nextKey = 1L
    private var lastSeq = 0L

    init {
        if (prefs.hasConfig()) connect(silent = true)
    }

    private fun ensureApi(): HubApi {
        val cfg = prefs.config()
        val cur = api
        if (cur != null && cur.cfg == cfg) return cur
        return HubApi(cfg).also { api = it }
    }

    fun connect(silent: Boolean = false) {
        if (!prefs.hasConfig()) {
            _state.update { it.copy(configured = false) }
            return
        }
        _state.update { it.copy(configured = true, checking = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val a = HubApi(prefs.config()).also { api = it }
                    a.health()
                    a.sessions()
                }
            }
            result.onSuccess { sessions ->
                _state.update {
                    it.copy(
                        checking = false, serverOk = true, sessions = sessions,
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        checking = false,
                        serverOk = false,
                        error = if (silent) null else (err.message ?: "连接失败"),
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                    )
                }
            }
        }
    }

    fun saveConfig(baseUrl: String, token: String, cwd: String) {
        prefs.baseUrl = normalizeBaseUrl(baseUrl)
        prefs.token = token.trim()
        prefs.cwd = cwd.trim()
        api = null
        _state.update {
            it.copy(baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd, showSettings = false)
        }
        connect()
        refreshSessions()
    }

    fun openSettings() {
        _state.update { it.copy(showSettings = true, error = null) }
    }

    fun closeSettings() {
        _state.update { it.copy(showSettings = false) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun refreshSessions() {
        if (!prefs.hasConfig()) return
        _state.update { it.copy(sessionsLoading = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().sessions() } }
            result.onSuccess { list ->
                _state.update { it.copy(sessions = list, sessionsLoading = false, serverOk = true) }
            }.onFailure { err ->
                _state.update {
                    it.copy(sessionsLoading = false, serverOk = false, error = err.message)
                }
            }
        }
    }

    /** 打开一个历史会话：先拉历史，再订阅 live 流（回放段忽略）。 */
    fun openSession(session: SessionItem) {
        sseJob?.cancel()
        lastSeq = 0L
        sseReady = CompletableDeferred()
        _state.update {
            it.copy(
                currentId = session.id,
                currentTitle = session.title,
                messages = emptyList(),
                streaming = session.status == "running" || session.status == "thinking",
                statusText = null,
                loadingHistory = true,
                error = null,
                showSettings = false,
            )
        }
        refreshSessions()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().history(session.id) }
            }
            if (_state.value.currentId != session.id) return@launch
            result.onSuccess { hist ->
                nextKey = (hist.maxOfOrNull { it.key } ?: 0L) + 1
                _state.update { it.copy(messages = hist, loadingHistory = false) }
            }.onFailure { err ->
                _state.update { it.copy(loadingHistory = false, error = err.message) }
            }
            startSse(session.id)
        }
    }

    fun newChat() {
        sseJob?.cancel()
        lastSeq = 0L
        nextKey = 1L
        _state.update {
            it.copy(
                currentId = null, currentTitle = "", messages = emptyList(),
                streaming = false, statusText = null, error = null, loadingHistory = false,
                showSettings = false,
            )
        }
    }

    private fun startSse(id: String) {
        sseJob?.cancel()
        sseReady = CompletableDeferred()
        var since = lastSeq
        var first = true
        sseJob = viewModelScope.launch {
            while (isActive && _state.value.currentId == id) {
                val apiNow = ensureApi()
                try {
                    apiNow.events(
                        id = id,
                        since = since,
                        firstConnect = first,
                        onLive = {
                            sseReady.complete(Unit)
                            first = false
                        },
                        onEvent = { seq, obj ->
                            if (seq > lastSeq) lastSeq = seq
                            applyEvent(id, obj)
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 4xx（401/404/409 锁冲突）重试无意义，直接报给用户
                    if (e is HubHttpException && e.code in 400..499) {
                        _state.update {
                            it.copy(error = e.message, streaming = false, statusText = null)
                        }
                        break
                    }
                }
                if (lastSeq > 0) since = lastSeq
                if (!isActive || _state.value.currentId != id) break
                delay(800)
            }
        }
    }

    fun send(text: String) {
        val body = text.trim()
        if (body.isEmpty() || _state.value.streaming) return
        val key = nextKey++
        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(key, "user", body),
                streaming = true, statusText = "正在连接…", error = null,
            )
        }
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                var id = _state.value.currentId
                if (id == null) {
                    val created = withContext(Dispatchers.IO) { apiNow.createSession(prefs.cwd) }
                    id = created.id
                    _state.update {
                        it.copy(
                            currentId = created.id,
                            currentTitle = body.lineSequence().first().take(40),
                        )
                    }
                    startSse(id)
                }
                withTimeoutOrNull(4000) { sseReady.await() }
                if (_state.value.thinking) {
                    withContext(Dispatchers.IO) { runCatching { apiNow.setThinking(id, "high") } }
                }
                withContext(Dispatchers.IO) { apiNow.prompt(id, body) }
                _state.update { it.copy(statusText = "思考中…") }
                refreshSessions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey++, "error", e.message ?: "发送失败"),
                    )
                }
            }
        }
    }

    fun abort() {
        val id = _state.value.currentId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { ensureApi().abort(id) } }
            _state.update { it.copy(streaming = false, statusText = null) }
        }
    }

    fun toggleThinking() {
        _state.update { it.copy(thinking = !it.thinking) }
    }

    fun deleteSession(session: SessionItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { ensureApi().delete(session.id) } }
            if (_state.value.currentId == session.id) newChat()
            refreshSessions()
        }
    }

    fun toggleExpand(key: Long) {
        _state.update { s ->
            s.copy(messages = s.messages.map {
                if (it.key == key) it.copy(expanded = !it.expanded) else it
            })
        }
    }

    private fun applyEvent(id: String, e: JSONObject) {
        if (_state.value.currentId != id) return
        when (e.optString("type")) {
            "user_message" -> {
                val text = e.optString("text")
                if (text.isBlank()) return
                if (_state.value.messages.lastOrNull()?.let { it.role == "user" && it.text == text } == true) return
                _state.update {
                    it.copy(messages = it.messages + ChatMessage(nextKey++, "user", text), streaming = true)
                }
            }

            "assistant_start" -> {
                if (_state.value.messages.lastOrNull()?.let { it.role == "assistant" && it.streaming } == true) return
                _state.update {
                    it.copy(
                        messages = it.messages + ChatMessage(nextKey++, "assistant", streaming = true),
                        streaming = true,
                    )
                }
            }

            "text_delta" -> appendAssistant(e.optString("delta"), thinking = false)
            "thinking_delta" -> appendAssistant(e.optString("delta"), thinking = true)

            "text_end" -> setLastAssistant(text = e.optString("text"))
            "thinking_end" -> setLastAssistant(reasoning = e.optString("text"))

            "assistant_message" -> {
                val text = e.optString("text")
                val thinking = e.optString("thinking")
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx >= 0) {
                        val old = s.messages[idx]
                        s.copy(messages = s.messages.toMutableList().also {
                            it[idx] = old.copy(
                                text = text.ifBlank { old.text },
                                reasoning = thinking.ifBlank { old.reasoning },
                                streaming = false,
                            )
                        })
                    } else if (text.isNotBlank()) {
                        s.copy(messages = s.messages + ChatMessage(nextKey++, "assistant", text))
                    } else s
                }
            }

            "tool_call", "tool_start" -> {
                val name = e.optString("name").ifBlank { "tool" }
                val args = e.opt("args")?.toString().orEmpty()
                _state.update {
                    it.copy(
                        messages = it.messages + ChatMessage(
                            nextKey++, "tool",
                            toolId = e.optString("id").ifBlank { null },
                            toolName = name,
                            toolDone = e.optString("type") == "tool_call",
                            text = if (args.length > 400) args.take(400) + "…" else args,
                        )
                    )
                }
            }

            "tool_end" -> {
                val tid = e.optString("id")
                val preview = e.optString("preview")
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also {
                        it[idx] = it[idx].copy(toolDone = true, text = preview.ifBlank { it[idx].text })
                    })
                }
            }

            "error" -> {
                val msg = e.optString("message").ifBlank { "发生错误" }
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey++, "error", msg),
                    )
                }
            }

            "settled" -> {
                _state.update { s ->
                    s.copy(
                        streaming = false, statusText = null,
                        messages = s.messages.map {
                            if (it.role == "assistant" && it.streaming) it.copy(streaming = false) else it
                        },
                    )
                }
                refreshSessions()
            }

            "status" -> {
                val status = e.optString("status")
                val label = when (status) {
                    "running" -> "正在回答…"
                    "thinking" -> "思考中…"
                    "compacting" -> "压缩上下文…"
                    else -> null
                }
                _state.update { it.copy(statusText = label) }
            }

            "retry" -> _state.update { it.copy(statusText = "重试中…") }
            "retry_end" -> _state.update { it.copy(statusText = null) }
            "compaction_end" -> _state.update { it.copy(statusText = null) }
            "session_renamed" -> {
                val name = e.optString("name")
                if (name.isNotBlank()) _state.update { it.copy(currentTitle = name) }
            }
        }
    }

    private fun appendAssistant(delta: String, thinking: Boolean) {
        if (delta.isEmpty()) return
        _state.update { s ->
            val idx = s.messages.indexOfLast { it.role == "assistant" && it.streaming }
            if (idx < 0) {
                val msg = ChatMessage(
                    nextKey++, "assistant", streaming = true,
                    text = if (thinking) "" else delta,
                    reasoning = if (thinking) delta else "",
                )
                return@update s.copy(messages = s.messages + msg, streaming = true)
            }
            val old = s.messages[idx]
            s.copy(
                statusText = if (thinking) s.statusText else null,
                messages = s.messages.toMutableList().also {
                    it[idx] = if (thinking) old.copy(reasoning = old.reasoning + delta)
                    else old.copy(text = old.text + delta)
                },
            )
        }
    }

    private fun setLastAssistant(text: String? = null, reasoning: String? = null) {
        _state.update { s ->
            val idx = s.messages.indexOfLast { it.role == "assistant" }
            if (idx < 0) return@update s
            val old = s.messages[idx]
            s.copy(messages = s.messages.toMutableList().also {
                it[idx] = old.copy(
                    text = text?.takeIf { t -> t.isNotBlank() } ?: old.text,
                    reasoning = reasoning?.takeIf { t -> t.isNotBlank() } ?: old.reasoning,
                )
            })
        }
    }
}
