package dev.pi.hub

import android.app.Application
import android.net.Uri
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
import java.io.File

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
    val thinkingLevel: String = "medium",
    val thinkingLevels: List<String> = listOf("off", "low", "medium", "high"),
    val models: List<ModelInfo> = emptyList(),
    val workspaces: List<Workspace> = emptyList(),
    val activeCwd: String = "",
    val showUsage: Boolean = false,
    val autoRead: Boolean = false,
    val attachments: List<PendingAttachment> = emptyList(),
    val speakingKey: Long? = null,
    val showSettings: Boolean = false,
    val baseUrl: String = "",
    val token: String = "",
    val cwd: String = "",
    /** 服务端 /stats 的上下文占用；失败/未拉到时为 null（仅不显示，不报错）。 */
    val contextUsage: ContextUsage? = null,
    val serverStats: RemoteStats? = null,
    /** `/v1/commands` 的 slash 候选（客户端 5 min 缓存）。 */
    val commands: List<SlashCommand> = emptyList(),
    /** 橙色 warn banner：扩展错误 / 导出提示等非阻断文案。 */
    val warnBanner: String? = null,
    /** 停止时从队列拿回来、待塞回输入框的文本。 */
    val draftRestore: String? = null,
    /** 导出完成、待分享的本地 HTML 路径。 */
    val shareFile: String? = null,
    val exporting: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val _state = MutableStateFlow(
        UiState(
            configured = prefs.hasConfig(),
            baseUrl = prefs.baseUrl,
            token = prefs.token,
            cwd = prefs.cwd,
            autoRead = prefs.autoRead,
            activeCwd = prefs.activeCwd,
            workspaces = prefs.workspaces.map { Workspace(it, workspaceName(it), true) },
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var ttsEngine: TtsEngine? = null
    private val tts: TtsEngine
        get() = ttsEngine ?: TtsEngine(getApplication()).also { engine ->
            engine.onError = { msg -> _state.update { it.copy(error = msg) } }
            ttsEngine = engine
        }

    private var api: HubApi? = null
    private var sseJob: Job? = null
    private var sseReady = CompletableDeferred<Unit>()
    private var nextKey = 1L
    private var lastSeq = 0L
    private var commandsAt = 0L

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
                    ConnectData(
                        sessions = a.sessions(),
                        models = runCatching { a.models() }.getOrDefault(emptyList()),
                        thinking = runCatching { a.thinking(null) }.getOrNull(),
                    )
                }
            }
            result.onSuccess { data ->
                _state.update {
                    it.copy(
                        checking = false, serverOk = true, sessions = data.sessions,
                        models = data.models,
                        thinkingLevel = data.thinking?.level ?: it.thinkingLevel,
                        thinkingLevels = data.thinking?.levels ?: it.thinkingLevels,
                        workspaces = mergeWorkspaces(data.sessions, prefs.workspaces),
                        activeCwd = prefs.activeCwd,
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                    )
                }
                refreshCommands()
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
                _state.update {
                    it.copy(
                        sessions = list, sessionsLoading = false, serverOk = true,
                        workspaces = mergeWorkspaces(list, prefs.workspaces),
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(sessionsLoading = false, serverOk = false, error = err.message)
                }
            }
        }
    }

    /** 打开一个历史会话：先拉历史，再订阅 live 流（回放段忽略）。 */
    fun openSession(session: SessionItem) {
        stopSpeaking()
        val cwd = session.cwd?.takeIf { it.isNotBlank() }
        if (cwd != null) {
            prefs.activeCwd = cwd
        }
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
                activeCwd = cwd ?: it.activeCwd,
                serverStats = null,
                contextUsage = null,
                warnBanner = null,
            )
        }
        refreshSessions()
        refreshThinking(session.id)
        refreshStats(session.id)
        refreshCommands()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().history(session.id) }
            }
            if (_state.value.currentId != session.id) return@launch
            result.onSuccess { hist ->
                nextKey = (hist.maxOfOrNull { it.key } ?: 0L) + 1
                _state.update { it.copy(messages = hist, loadingHistory = false, serverOk = true) }
            }.onFailure { err ->
                _state.update { it.copy(loadingHistory = false, error = err.message) }
            }
            startSse(session.id)
        }
    }

    fun newChat(workspace: String? = null) {
        stopSpeaking()
        val cwd = (workspace ?: _state.value.activeCwd).ifBlank { prefs.cwd }
        prefs.activeCwd = cwd
        sseJob?.cancel()
        lastSeq = 0L
        nextKey = 1L
        _state.update {
            it.copy(
                currentId = null, currentTitle = "", messages = emptyList(),
                streaming = false, statusText = null, error = null, loadingHistory = false,
                showSettings = false, activeCwd = cwd,
                contextUsage = null, serverStats = null, draftRestore = null,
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

    fun addAttachment(uri: Uri, isImage: Boolean) {
        viewModelScope.launch {
            val (name, size) = withContext(Dispatchers.IO) { queryFileMeta(getApplication(), uri) }
            val st = _state.value
            val imageCount = st.attachments.count { it.isImage }
            if (isImage && imageCount >= 4) {
                _state.update { it.copy(error = "最多一次发送 4 张图片") }
                return@launch
            }
            if (!isImage && size > 32L * 1024 * 1024) {
                _state.update { it.copy(error = "文件超过 32 MB：$name") }
                return@launch
            }
            if (st.attachments.size >= 5) {
                _state.update { it.copy(error = "一次最多 5 个附件") }
                return@launch
            }
            _state.update {
                it.copy(
                    attachments = it.attachments + PendingAttachment(
                        id = it.attachments.size.toLong() + System.currentTimeMillis() % 100000,
                        uri = uri, name = name, isImage = isImage, size = size,
                    ),
                    error = null,
                )
            }
        }
    }

    fun removeAttachment(id: Long) {
        _state.update { s -> s.copy(attachments = s.attachments.filterNot { it.id == id }) }
    }

    fun speakMessage(msg: ChatMessage) {
        if (msg.text.isBlank()) return
        if (_state.value.speakingKey == msg.key) {
            stopSpeaking()
            return
        }
        startSpeaking(msg)
    }

    private fun startSpeaking(msg: ChatMessage) {
        _state.update { it.copy(speakingKey = msg.key) }
        viewModelScope.launch(Dispatchers.Main) {
            tts.speak(ttsPlainText(msg.text)) {
                _state.update { it.copy(speakingKey = null) }
            }
        }
    }

    fun stopSpeaking() {
        _state.update { it.copy(speakingKey = null) }
        ttsEngine?.stop()
    }

    fun toggleAutoRead() {
        val value = !_state.value.autoRead
        prefs.autoRead = value
        _state.update { it.copy(autoRead = value) }
        if (!value) stopSpeaking()
    }

    fun send(text: String) {
        val st0 = _state.value
        val atts = st0.attachments
        val typed = text.trim()
        if ((typed.isEmpty() && atts.isEmpty()) || st0.streaming) return
        val body = typed.ifEmpty { if (atts.any { it.isImage }) "请看这些图片。" else "请查看附件。" }
        stopSpeaking()
        val attachmentNote = atts.joinToString("") { "\n\n📎 ${it.name}" }
        val key = nextKey++
        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(key, "user", body + attachmentNote),
                attachments = emptyList(),
                streaming = true, statusText = "正在连接…", error = null,
            )
        }
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                var id = _state.value.currentId
                if (id == null) {
                    val cwd = _state.value.activeCwd.ifBlank { prefs.cwd }
                    val created = withContext(Dispatchers.IO) { apiNow.createSession(cwd) }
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
                val level = _state.value.thinkingLevel
                if (level.isNotBlank()) {
                    withContext(Dispatchers.IO) { runCatching { apiNow.setThinking(id, level) } }
                }
                var promptText = body
                var images = emptyList<ImagePayload>()
                if (atts.isNotEmpty()) {
                    _state.update { it.copy(statusText = "上传附件…") }
                    val imageAtts = atts.filter { it.isImage }
                    val failures = ArrayList<String>()
                    images = withContext(Dispatchers.IO) {
                        imageAtts.mapNotNull { att ->
                            runCatching { loadImagePayload(getApplication(), att.uri) }
                                .onFailure { err ->
                                    android.util.Log.e("pi-hub", "image load failed: ${att.name}", err)
                                    failures += "${att.name}: ${err.message}"
                                }
                                .getOrNull()
                        }
                    }
                    if (imageAtts.isNotEmpty() && images.isEmpty()) {
                        throw IllegalStateException("图片读取失败（${failures.joinToString("; ")}）")
                    }
                    val docs = atts.filterNot { it.isImage }
                    val paths = withContext(Dispatchers.IO) {
                        docs.map { att ->
                            val bytes = readBytes(getApplication(), att.uri)
                            apiNow.upload(att.name, bytes)
                        }
                    }
                    if (paths.isNotEmpty()) {
                        promptText += paths.joinToString("") { "\n\n[附件] $it" }
                    }
                }
                withContext(Dispatchers.IO) { apiNow.prompt(id, promptText, images) }
                _state.update { it.copy(statusText = "思考中…", serverOk = true) }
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

    /** 停止：先清队列拿回未发送的 steer/followUp 塞回输入框，再 abort；clear 失败就直接 abort。 */
    fun abort() {
        val id = _state.value.currentId ?: return
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                runCatching { ensureApi().clearQueue(id) }.getOrNull()
            }
            val restored = snapshot?.texts.orEmpty()
            if (restored.isNotEmpty()) {
                _state.update { it.copy(draftRestore = restored.joinToString("\n")) }
            }
            withContext(Dispatchers.IO) { runCatching { ensureApi().abort(id) } }
            _state.update { it.copy(streaming = false, statusText = null) }
        }
    }

    fun consumeDraftRestore() {
        _state.update { it.copy(draftRestore = null) }
    }

    fun clearWarn() {
        _state.update { it.copy(warnBanner = null) }
    }

    fun consumeShareFile() {
        _state.update { it.copy(shareFile = null) }
    }

    /** 拉 `/v1/sessions/:id/stats`：只为底部 ctx chip 与用量弹窗，失败静默。 */
    private fun refreshStats(sessionId: String? = _state.value.currentId) {
        val id = sessionId ?: return
        if (!prefs.hasConfig()) return
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                runCatching { ensureApi().stats(id) }.getOrNull()
            } ?: return@launch
            if (_state.value.currentId != id) return@launch
            _state.update { it.copy(serverStats = stats, contextUsage = stats.contextUsage) }
        }
    }

    /** slash 候选：启动/进入会话时拉一次，5 min 内不重复拉；失败静默（不弹横幅）。 */
    private fun refreshCommands() {
        if (!prefs.hasConfig()) return
        if (commandsAt > 0 && System.currentTimeMillis() - commandsAt < 5 * 60 * 1000L) return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { ensureApi().commands() }.getOrNull()
            } ?: return@launch
            commandsAt = System.currentTimeMillis()
            _state.update { it.copy(commands = list) }
        }
    }

    /** 导出当前会话 HTML 到 cacheDir，交给 UI 用 FileProvider 分享。 */
    fun exportCurrent() {
        val id = _state.value.currentId
        if (id == null) {
            _state.update { it.copy(warnBanner = "还没有可导出的会话") }
            return
        }
        if (_state.value.exporting) return
        _state.update { it.copy(exporting = true, statusText = "正在导出…", warnBanner = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val apiNow = ensureApi()
                    val exported = apiNow.exportSession(id)
                    // L0 的 GET /v1/files 未上线时这里是 404 no_route，由 UI 提示降级
                    val bytes = apiNow.download(exported.path)
                    val name = exported.path.substringAfterLast('/').ifBlank { "session-$id.html" }
                    val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                    File(dir, name).apply { writeBytes(bytes) }
                }
            }
            _state.update { it.copy(exporting = false, statusText = null) }
            result.onSuccess { file ->
                _state.update { it.copy(shareFile = file.absolutePath) }
            }.onFailure { err ->
                val msg = when {
                    err is HubHttpException && err.errorCode == "nothing_to_export" -> "当前会话还没有内容"
                    err is HubHttpException && err.code == 409 -> "当前会话还没有内容"
                    err is HubHttpException && err.errorCode == "file_not_found" -> "服务端找不到导出文件"
                    err is HubHttpException && err.code == 404 -> "服务端未支持导出下载"
                    else -> "导出失败：${err.message}"
                }
                _state.update { it.copy(warnBanner = msg) }
            }
        }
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
                val usage = parseUsage(e.optJSONObject("usage"))
                val model = e.optString("model").takeIf { it.isNotBlank() }
                val provider = e.optString("provider").takeIf { it.isNotBlank() }
                val duration = if (e.isNull("durationMs")) null else e.optLong("durationMs")
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx >= 0) {
                        val old = s.messages[idx]
                        s.copy(messages = s.messages.toMutableList().also {
                            it[idx] = old.copy(
                                text = text.ifBlank { old.text },
                                reasoning = thinking.ifBlank { old.reasoning },
                                usage = usage ?: old.usage,
                                model = model ?: old.model,
                                provider = provider ?: old.provider,
                                durationMs = duration ?: old.durationMs,
                                streaming = false,
                            )
                        })
                    } else if (text.isNotBlank()) {
                        s.copy(messages = s.messages + ChatMessage(
                            nextKey++, "assistant", text,
                            usage = usage, model = model, provider = provider, durationMs = duration,
                        ))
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

            "tool_progress" -> {
                // 长命令/长输出不再静默：按 toolCallId 把卡片内容换成最新 preview。
                // tool_end 之后会再覆盖一次（带 isError/最终结果），顺序天然不打架。
                val tid = e.optString("id")
                val preview = e.optString("preview")
                if (tid.isBlank() || preview.isBlank()) return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also { it[idx] = it[idx].copy(text = preview) })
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
                if (_state.value.autoRead) {
                    _state.value.messages.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }
                        ?.let { startSpeaking(it) }
                }
                refreshSessions()
                refreshStats(id)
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

            // 压缩/分支摘要重试：别让用户以为卡住了
            "summarization_retry" -> {
                val phase = e.optString("phase")
                val attempt = if (e.isNull("attempt")) 0 else e.optInt("attempt", 0)
                val maxAttempts = if (e.isNull("maxAttempts")) 0 else e.optInt("maxAttempts", 0)
                val label = when {
                    phase == "finished" -> null
                    attempt > 0 && maxAttempts > 0 -> "正在压缩（重试 $attempt/$maxAttempts）"
                    else -> "正在压缩…"
                }
                _state.update { it.copy(statusText = label) }
            }

            // 扩展报错不阻断对话：橙色 banner，可手动关掉
            "extension_error" -> {
                // 服务端对缺失字段发 JSON null，optString 会给出字面量 "null"，这里滤掉
                val ext = e.stringOrNull("extensionPath")?.substringAfterLast('/') ?: "扩展"
                val err = e.stringOrNull("error") ?: "未知错误"
                val event = e.stringOrNull("event")
                val detail = if (event == null) err else "$event: $err"
                _state.update { it.copy(warnBanner = "$ext — $detail") }
            }

            // 流式期间的累计用量（服务端 500ms 节流）：更新“生成中”气泡的 token 数
            "usage" -> {
                val usage = parseUsage(e.optJSONObject("usage")) ?: return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also { it[idx] = it[idx].copy(usage = usage) })
                }
            }

            // TODO: entry_appended（扩展写入的自定义条目）本批忽略，不渲染。
            "entry_appended" -> Unit

            "thinking_level" -> {
                val level = e.optString("level")
                if (level.isNotBlank()) _state.update { it.copy(thinkingLevel = level) }
            }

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

    fun refreshThinking(sessionId: String? = _state.value.currentId) {
        if (!prefs.hasConfig()) return
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { ensureApi().thinking(sessionId) }.getOrNull()
            } ?: return@launch
            _state.update {
                it.copy(thinkingLevel = info.level, thinkingLevels = info.levels)
            }
        }
    }

    fun setThinkingLevel(level: String) {
        _state.update { it.copy(thinkingLevel = level) }
        val id = _state.value.currentId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { ensureApi().setThinking(id, level) } }
        }
    }

    fun forkFromMessage(msg: ChatMessage) {
        val id = _state.value.currentId ?: return
        if (_state.value.streaming) return
        val messages = _state.value.messages
        val index = messages.indexOfFirst { it.key == msg.key }
        var userCount = 0
        var nextUserIndex: Int? = null
        if (index >= 0) {
            for (i in messages.indices) {
                if (messages[i].role != "user") continue
                if (i > index) {
                    nextUserIndex = userCount
                    break
                }
                userCount += 1
            }
        }
        // 后面还有 user 消息 → 从那条消息处分叉（保留本条回答）；
        // 已经是最新一条 → clone 当前分支（“从这里继续”）。
        val clone = index < 0 || nextUserIndex == null
        _state.update { it.copy(statusText = "正在分叉…", error = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().fork(id, null, nextUserIndex, clone) }
            }
            res.onSuccess { session ->
                if (session == null) {
                    _state.update { it.copy(statusText = null, error = "分叉被取消") }
                } else {
                    openSession(session)
                }
            }.onFailure { err ->
                _state.update { it.copy(statusText = null, error = err.message) }
            }
        }
    }

    fun showUsage() {
        _state.update { it.copy(showUsage = true) }
    }

    fun hideUsage() {
        _state.update { it.copy(showUsage = false) }
    }

    fun selectWorkspace(path: String) {
        prefs.activeCwd = path
        _state.update { it.copy(activeCwd = path) }
    }

    fun addWorkspace(rawPath: String) {
        val path = rawPath.trim()
        if (path.isEmpty()) return
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                runCatching { ensureApi().checkWorkspace(path) }.getOrNull()
            }
            if (obj == null) {
                _state.update { it.copy(error = "无法校验目录") }
                return@launch
            }
            if (!obj.optBoolean("exists") || !obj.optBoolean("isDir")) {
                _state.update { it.copy(error = "目录不存在：${obj.optString("path")}") }
                return@launch
            }
            val abs = obj.optString("path")
            val saved = (prefs.workspaces + abs).distinct()
            prefs.workspaces = saved
            prefs.activeCwd = abs
            _state.update {
                it.copy(
                    workspaces = mergeWorkspaces(it.sessions, saved),
                    activeCwd = abs,
                    error = null,
                )
            }
            refreshSessions()
        }
    }

    fun removeWorkspace(path: String) {
        val saved = prefs.workspaces - path
        prefs.workspaces = saved
        _state.update {
            it.copy(
                workspaces = mergeWorkspaces(it.sessions, saved),
                activeCwd = if (it.activeCwd == path) prefs.cwd else it.activeCwd,
            )
        }
    }

    private fun mergeWorkspaces(sessions: List<SessionItem>, saved: List<String>): List<Workspace> {
        val map = LinkedHashMap<String, Workspace>()
        saved.forEach { map[it] = Workspace(it, workspaceName(it), true) }
        sessions.mapNotNull { s -> s.cwd?.takeIf { it.isNotBlank() } }
            .distinct()
            .sortedByDescending { cwd -> sessions.filter { it.cwd == cwd }.maxOfOrNull { it.updatedMs } ?: 0L }
            .forEach { if (!map.containsKey(it)) map[it] = Workspace(it, workspaceName(it), false) }
        return map.values.toList()
    }

    override fun onCleared() {
        ttsEngine?.shutdown()
        super.onCleared()
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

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


private data class ConnectData(
    val sessions: List<SessionItem>,
    val models: List<ModelInfo>,
    val thinking: ThinkingInfo?,
)

fun workspaceName(path: String): String {
    val clean = path.trimEnd('/')
    if (clean.isEmpty()) return "其他"
    return clean.substringAfterLast('/').ifBlank { clean }
}
