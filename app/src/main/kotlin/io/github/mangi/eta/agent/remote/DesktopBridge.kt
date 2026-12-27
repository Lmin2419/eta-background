package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.core.catchUnlessCancelled
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import io.github.mangi.eta.agent.model.AgentHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 随消息发送的一张图片：已编码的字节以 base64 传给桌面。 */
internal data class DesktopImage(val mediaType: String, val base64: String)

internal data class DesktopSessionsState(
    val rows: List<DesktopSessionRow> = emptyList(),
    val workspaces: List<DesktopWorkspace> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    /** 列表来自上次的本地缓存，还没和电脑核对过。 */
    val cached: Boolean = false,
)

/**
 * 进程内唯一的电脑端镜像：一条连接、会话列表、已打开会话的状态缓存与待审批列表。
 *
 * 界面进入时 [acquire]，离开时 [release]；最后一个界面离开 45 秒后才断开，
 * 切到别的 App 再回来不用重连。重连成功后自动按各会话的 cursor 续订，只补差量。
 */
internal object DesktopBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val client = DesktopBridgeClient(AgentHttpClient.client, scope)

    private val _sessions = MutableStateFlow(DesktopSessionsState())
    val sessions: StateFlow<DesktopSessionsState> = _sessions.asStateFlow()

    private val _approvals = MutableStateFlow<List<DesktopApproval>>(emptyList())
    val approvals: StateFlow<List<DesktopApproval>> = _approvals.asStateFlow()

    private val _catalog = MutableStateFlow<DesktopModelCatalog?>(null)
    val catalog: StateFlow<DesktopModelCatalog?> = _catalog.asStateFlow()

    private val _config = MutableStateFlow<DesktopBridgeConfig?>(null)
    val config: StateFlow<DesktopBridgeConfig?> = _config.asStateFlow()

    private val _questions = MutableStateFlow<List<DesktopQuestion>>(emptyList())
    /** Agent 正在等待回答的提问（含计划审阅），手机和桌面先答者生效。 */
    val questions: StateFlow<List<DesktopQuestion>> = _questions.asStateFlow()

    private val _server = MutableStateFlow<DesktopServerInfo?>(null)
    val server: StateFlow<DesktopServerInfo?> = _server.asStateFlow()

    private val _turns = MutableSharedFlow<DesktopTurnEvent>(extraBufferCapacity = 32)
    /** 任一会话一轮结束（用于完成提醒）。 */
    val turns: SharedFlow<DesktopTurnEvent> = _turns.asSharedFlow()

    private val _unread = MutableStateFlow<Set<String>>(emptySet())
    /** 在手机上没看着时跑完的会话（与桌面的「完成未读」一致），打开后清除。 */
    val unread: StateFlow<Set<String>> = _unread.asStateFlow()

    /** 这次连接收到了电脑共享的已读记录：未读以电脑为准，手机不再自己记。 */
    @Volatile private var readingLive = false
    /** 共享已读记录里各会话最近完成的轮次，看着会话时按它回执。 */
    private val completedTurns = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private val _errors = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 16)
    /** 轮次外的会话错误：(sessionId, message)。 */
    val errors: SharedFlow<Pair<String, String>> = _errors.asSharedFlow()

    private val _scheduleChanges = MutableStateFlow(0L)
    /** 电脑上的定时任务每变化一次加一（插件 1.0.0 的 `schedule` 推送），定时任务页据此重新拉取。 */
    val scheduleChanges: StateFlow<Long> = _scheduleChanges.asStateFlow()

    private val _touched = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** 本机看到会话最近一次开始或结束运行的时间，用来把刚动过的会话排进「最近任务」。 */
    val touched: StateFlow<Map<String, Long>> = _touched.asStateFlow()

    /** 每个会话没发出去的输入，离开再回来还在（只存在内存里）。 */
    private val drafts = ConcurrentHashMap<String, String>()

    fun draft(sessionId: String): String = drafts[sessionId].orEmpty()

    fun setDraft(sessionId: String, text: String) {
        if (text.isEmpty()) drafts.remove(sessionId) else drafts[sessionId] = text
    }

    /** App 在后台：暂停逐字推送（退订正在看的会话），心跳放宽到 60 秒。 */
    @Volatile var background: Boolean = false
        private set
    private var cacheFile: File? = null

    private val states = ConcurrentHashMap<String, MutableStateFlow<DesktopSessionState>>()

    /** 正在看的会话；子代理会话记着主会话 id 与模式，重连后按同一地址续订。 */
    private data class FollowTarget(val parentId: String?, val mode: String?)
    private val followed = ConcurrentHashMap<String, FollowTarget>()
    private val targets = ConcurrentHashMap<String, FollowTarget>()

    private var users = 0
    private var releaseJob: Job? = null
    private var store: DesktopBridgeConfigStore? = null
    private var connectivity: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        scope.launch { client.pushes.collect(::dispatch) }
        scope.launch { client.connections.collect(::onConnected) }
    }

    /** 读入配对信息、偏好和上次的会话列表，但不连接；主界面的入口靠它知道是否已配对。 */
    @Synchronized
    fun prepare(context: Context) {
        val appContext = context.applicationContext
        DesktopLinkSettings.init(appContext)
        if (cacheFile == null) {
            cacheFile = File(appContext.cacheDir, SESSIONS_CACHE)
            if (!_sessions.value.loaded) loadCachedSessions()
        }
        if (store == null) store = DesktopBridgeConfigStore(appContext)
        if (_config.value == null) _config.value = runCatching { store?.load() }.getOrNull()
    }

    @Synchronized
    fun acquire(context: Context) {
        users++
        releaseJob?.cancel()
        releaseJob = null
        val appContext = context.applicationContext
        prepare(appContext)
        registerNetworkCallback(appContext)
        val config = _config.value
        if (config != null && config.isComplete && DesktopLinkSettings.state.value.enabled &&
            client.state.value is DesktopBridgeClient.State.Idle) client.start(config)
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(IDLE_DISCONNECT_MS)
            synchronized(this@DesktopBridge) {
                if (users == 0) {
                    client.stop()
                    unregisterNetworkCallback()
                }
            }
        }
    }

    /** 保存新配置并立即用它重连。 */
    fun configure(context: Context, config: DesktopBridgeConfig) {
        val target = store ?: DesktopBridgeConfigStore(context.applicationContext).also { store = it }
        target.save(config)
        _config.value = config
        _sessions.value = DesktopSessionsState()
        _approvals.value = emptyList()
        _questions.value = emptyList()
        runCatching { cacheFile?.delete() }
        states.clear()
        if (config.isComplete && DesktopLinkSettings.state.value.enabled) client.start(config) else client.stop()
        DesktopLinkController.sync(context)
    }

    fun clearConfig(context: Context) {
        (store ?: DesktopBridgeConfigStore(context.applicationContext)).clear()
        _config.value = null
        client.stop()
        _sessions.value = DesktopSessionsState()
        _questions.value = emptyList()
        runCatching { cacheFile?.delete() }
        states.clear()
        DesktopLinkController.sync(context)
    }

    fun retry() {
        val config = _config.value ?: return
        if (!DesktopLinkSettings.state.value.enabled) return
        if (client.state.value is DesktopBridgeClient.State.Unauthorized || client.state.value is DesktopBridgeClient.State.Idle) {
            client.start(config)
        } else {
            client.reconnectNow(dropCurrent = false)
        }
    }

    // ---- 会话 --------------------------------------------------------------

    fun sessionState(sessionId: String): StateFlow<DesktopSessionState> = stateFlow(sessionId).asStateFlow()

    private fun stateFlow(sessionId: String) =
        states.getOrPut(sessionId) { MutableStateFlow(DesktopSessionState(sessionId)) }

    /** 打开会话：已有缓存时立刻可见，并按 cursor 续订只补差量。子代理对话传入主会话 id。 */
    fun follow(sessionId: String, parentId: String? = null, mode: String? = null) {
        val target = FollowTarget(parentId, mode)
        followed[sessionId] = target
        _unread.update { it - sessionId }
        targets[sessionId] = target
        stateFlow(sessionId)
        if (client.isConnected && !background) scope.launch { sendFollow(sessionId) }
        // 在手机上打开 = 看过了（连手动标的未读一起清掉），电脑侧栏同步变成已读。
        if (parentId == null && supports("reading") && client.isConnected) scope.launch { markReading(sessionId, "read") }
    }

    /** 标为未读 / 已读：和桌面侧栏右键里的同一个开关，两边一起变。 */
    suspend fun setUnread(sessionId: String, unread: Boolean) {
        _unread.update { if (unread) it + sessionId else it - sessionId }
        try {
            markReading(sessionId, if (unread) "unread" else "read", quiet = false)
        } catch (error: Exception) {
            _unread.update { if (unread) it - sessionId else it + sessionId }
            throw error
        }
    }

    private suspend fun markReading(sessionId: String, action: String, throughTurn: Int? = null, quiet: Boolean = true) {
        val params = buildMap<String, JsonElement> {
            put("sessionId", JsonPrimitive(sessionId))
            put("action", JsonPrimitive(action))
            throughTurn?.let { put("throughTurn", JsonPrimitive(it)) }
        }
        if (quiet) catchUnlessCancelled { client.call("reading.mark", params) } else client.call("reading.mark", params)
    }

    /**
     * 电脑推来的已读记录。正在手机上看着的会话跑完一轮就回执已读（和桌面正看着的会话一样），
     * 手动标的未读留着，等下次打开才清。
     */
    private fun applyReading(items: List<DesktopReading>, baseline: Boolean) {
        readingLive = true
        if (baseline) completedTurns.clear()
        for (item in items) completedTurns[item.sessionId] = item.completedTurn
        val viewing = if (background) emptySet() else followed.filterValues { it.parentId == null }.keys
        val read = items.filter { !it.unread || (it.sessionId in viewing && !it.manual) }.map { it.sessionId }.toSet()
        val unread = items.map { it.sessionId }.toSet() - read
        _unread.update { current -> (if (baseline) emptySet() else current) - read + unread }
        for (item in items) if (item.unread && !item.manual && item.sessionId in viewing) {
            scope.launch { markReading(item.sessionId, "acknowledge", item.completedTurn) }
        }
    }

    /**
     * 前后台切换。后台时退订所有正在看的会话（不再收逐字输出）并放宽心跳，
     * 只保留状态、审批、提问和完成推送；回到前台按 cursor 续订，只补差量。
     */
    fun setBackground(value: Boolean) {
        if (background == value) return
        background = value
        client.setHeartbeat(if (value) BACKGROUND_HEARTBEAT_MS else FOREGROUND_HEARTBEAT_MS)
        if (!client.isConnected) return
        val sessions = followed.keys.toList()
        scope.launch {
            for (sessionId in sessions) {
                if (value) runCatching { client.call("sessions.unfollow", mapOf("sessionId" to JsonPrimitive(sessionId))) }
                else sendFollow(sessionId)
            }
            // 回到前台再对一次列表：后台期间漏掉的「已停止」在这里补上，运行条不会一直挂着。
            if (!value) refreshSessions()
            // 后台时跑完的、正开着的会话：回到前台就算看过了。
            if (!value && readingLive) for (sessionId in sessions) {
                if (sessionId in _unread.value && targets[sessionId]?.parentId == null) {
                    _unread.update { it - sessionId }
                    markReading(sessionId, "acknowledge", completedTurns[sessionId])
                }
            }
        }
    }

    fun isFollowing(sessionId: String): Boolean = followed.containsKey(sessionId)

    fun unfollow(sessionId: String) {
        followed.remove(sessionId)
        if (client.isConnected) scope.launch {
            runCatching { client.call("sessions.unfollow", mapOf("sessionId" to JsonPrimitive(sessionId))) }
        }
        trimCache()
    }

    private fun MutableMap<String, JsonElement>.putAddress(sessionId: String) {
        put("sessionId", JsonPrimitive(sessionId))
        targets[sessionId]?.parentId?.let { parent ->
            put("parentId", JsonPrimitive(parent))
            targets[sessionId]?.mode?.let { put("mode", JsonPrimitive(it)) }
        }
    }

    private suspend fun sendFollow(sessionId: String) {
        val state = stateFlow(sessionId).value
        val params = buildMap<String, JsonElement> {
            putAddress(sessionId)
            if (state.loaded && state.cursor >= 0) put("afterSeq", JsonPrimitive(state.cursor))
        }
        try {
            client.call("sessions.follow", params)
        } catch (error: DesktopBridgeException) {
            stateFlow(sessionId).update { it.copy(error = error.message) }
        }
    }

    /** 向电脑要一份完整列表。推送能跟上绝大多数变化，这里用于首次加载、手动刷新和自愈。 */
    suspend fun refreshSessions() {
        if (_sessions.value.loading) return
        _sessions.update { it.copy(loading = true) }
        // 发请求前就在跑的会话；请求期间新开的轮次不受这次列表影响。
        val runningBefore = states.filterValues { it.value.running }.keys.toSet()
        try {
            val data = client.call("sessions.list").jsonObject
            val rows = (data["sessions"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseSessionRow) }
            val workspaces = (data["workspaces"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseWorkspace) }
            _sessions.value = DesktopSessionsState(rows = rows, workspaces = workspaces, loaded = true)
            settleStaleRunning(runningBefore, rows)
            saveCachedSessions(data)
        } catch (error: DesktopBridgeException) {
            _sessions.update { it.copy(loading = false, error = error.message) }
        } catch (error: kotlinx.coroutines.CancellationException) {
            _sessions.update { it.copy(loading = false) }
            throw error
        }
    }

    /**
     * 列表说已经停了、会话页却还亮着运行条：电脑上任务结束的那条推送没收到。以列表为准收掉，
     * 正在输出的回复除外（那说明确实还在跑，列表晚了）。
     */
    private fun settleStaleRunning(runningBefore: Set<String>, rows: List<DesktopSessionRow>) {
        for (row in rows) {
            states[row.id]?.update { state -> if (state.subagentsRunning == row.subagentsRunning) state else state.copy(subagentsRunning = row.subagentsRunning) }
            if (row.running || row.id !in runningBefore) continue
            states[row.id]?.update { state ->
                if (!state.running || state.live != null) state
                else state.copy(running = false, pendingCommitSeq = null, handoff = emptyList())
            }
        }
    }

    suspend fun refreshCatalog() {
        // 切换模型时重新取电脑校验过的清单。刷新失败保留上一份，不把断线当成未配置。
        val data = try { client.call("models.list") as? JsonObject } catch (_: DesktopBridgeException) { null }
        if (data != null) _catalog.value = DesktopBridgeProtocol.parseCatalog(data)
    }

    suspend fun createSession(workspaceId: String?, cwd: String?, agentPreset: String? = null): DesktopCreatedSession {
        val params = buildMap<String, JsonElement> {
            workspaceId?.let { put("workspaceId", JsonPrimitive(it)) }
            if (workspaceId == null) cwd?.let { put("cwd", JsonPrimitive(it)) }
            agentPreset?.let { put("agentPreset", JsonPrimitive(it)) }
        }
        val data = try { client.call("sessions.create", params) } catch (error: DesktopBridgeException) {
            return desktopRecoveredWorkspaceSession(error) ?: throw error
        }
        return desktopCreatedSession(data)
            ?: throw DesktopBridgeException("session-create/no-id", AppStrings.get(R.string.desktop_err_no_session, "电脑没有返回会话"))
    }

    /**
     * 发送一条消息。[interrupt] 对应 PANG 的“打断并发送”：先停掉当前轮次再排队，
     * 桌面会在停稳后立刻开始新一轮。
     */
    suspend fun prompt(
        sessionId: String,
        text: String,
        images: List<DesktopImage> = emptyList(),
        interrupt: Boolean = false,
        steer: Boolean = false,
        files: List<DesktopFile> = emptyList(),
        previews: List<String> = emptyList(),
    ) {
        val requestId = UUID.randomUUID().toString()
        val flow = stateFlow(sessionId)
        val running = flow.value.running
        if (targets[sessionId]?.parentId == null) DesktopLinkSettings.markWatched(sessionId)
        val echoText = (listOf(text) + files.map { AppStrings.get(R.string.desktop_echo_file, "[文件] %1\$s", it.name) }).filter { it.isNotBlank() }.joinToString("\n")
        flow.update { it.addEcho(DesktopEcho(requestId, echoText, queued = running && !interrupt && !steer, images = previews)) }
        try {
            if (interrupt && running) runCatching { cancel(sessionId) }
            if (targets[sessionId]?.parentId != null) {
                // 子代理对话：经 subagents 服务投递（只有可继续的子代理接受）。
                client.call(
                    "subagents.prompt",
                    mapOf(
                        "childSessionId" to JsonPrimitive(sessionId),
                        "text" to JsonPrimitive(text),
                        "mode" to JsonPrimitive(if (steer) "steer" else "queue"),
                        "requestId" to JsonPrimitive(requestId),
                        "timeZone" to JsonPrimitive(TimeZone.getDefault().id),
                    ),
                )
                return
            }
            val params = buildMap<String, JsonElement> {
                put("sessionId", JsonPrimitive(sessionId))
                put("text", JsonPrimitive(text))
                put("mode", JsonPrimitive(if (steer) "steer" else "queue"))
                put("requestId", JsonPrimitive(requestId))
                put("timeZone", JsonPrimitive(TimeZone.getDefault().id))
                if (images.isNotEmpty()) {
                    put("images", JsonArray(images.map { image ->
                        JsonObject(mapOf("mediaType" to JsonPrimitive(image.mediaType), "data" to JsonPrimitive(image.base64)))
                    }))
                }
                if (files.isNotEmpty()) {
                    put("files", JsonArray(files.map { file ->
                        JsonObject(mapOf("name" to JsonPrimitive(file.name), "data" to JsonPrimitive(file.base64)))
                    }))
                }
            }
            client.call("sessions.prompt", params, timeoutMs = if (images.isEmpty() && files.isEmpty()) 20_000 else 120_000)
        } catch (error: DesktopBridgeException) {
            flow.update { it.removeEcho(requestId) }
            throw error
        }
    }

    /**
     * 分支：在 [atSeq]（含这一条）处把会话切成一个新会话，和桌面「分支」按钮同一个切点；
     * 为空时切在最近一轮结束处。新会话沿用原会话的模型，标题是「原标题 (n)」。返回新会话 id。
     */
    suspend fun fork(sessionId: String, atSeq: Long?): DesktopCreatedSession {
        val params = buildMap<String, JsonElement> {
            put("sessionId", JsonPrimitive(sessionId))
            atSeq?.let { put("atSeq", JsonPrimitive(it)) }
        }
        val data = try { client.call("sessions.fork", params, timeoutMs = 60_000) } catch (error: DesktopBridgeException) {
            return desktopRecoveredWorkspaceSession(error) ?: throw error
        }
        val created = desktopCreatedSession(data)
            ?: throw DesktopBridgeException("bad-response", AppStrings.get(R.string.desktop_err_no_session, "电脑没有返回会话"))
        // The workspace association may have changed; do not synthesize a row from the old workspace.
        if (created.workspaceMoved) return created
        val childId = created.sessionId
        val title = (data as? JsonObject)?.string("title")
        val source = _sessions.value.rows.firstOrNull { it.id == sessionId }
        // 新会话的推送随后就到；先放进列表和会话状态，打开时标题、工作区不会先空着。
        upsertRow((_sessions.value.rows.firstOrNull { it.id == childId } ?: DesktopSessionRow(
            id = childId, title = title, updatedAt = System.currentTimeMillis(), running = false, blank = false, live = true,
            cwd = source?.cwd, parentId = null, subagent = false, workspaceId = source?.workspaceId, pinned = false,
        )).let { row -> if (title != null) row.copy(title = title) else row })
        if (title != null) stateFlow(childId).update { it.copy(title = title) }
        return created
    }

    /** 上一轮出错时让电脑接着做（桌面的「重试」）。旧版 DSH 不支持时抛 `unsupported`，由界面改为重发。 */
    suspend fun retryTurn(sessionId: String) {
        client.call("sessions.retry", mapOf("sessionId" to JsonPrimitive(sessionId), "requestId" to JsonPrimitive(UUID.randomUUID().toString())))
    }

    internal data class FileCandidate(val path: String, val directory: Boolean) {
        fun mention(): String {
            val value = if (directory) path.trimEnd('/') + "/" else path
            return if (value.any(Char::isWhitespace)) "@\"$value\"" else "@$value"
        }
    }

    internal suspend fun completeFiles(sessionId: String, query: String): List<FileCandidate> {
        val data = client.call("files.complete", mapOf(
            "sessionId" to JsonPrimitive(sessionId), "query" to JsonPrimitive(query),
        )).jsonObject
        return (data["items"] as? JsonArray).orEmpty().take(24).mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val path = row.string("path") ?: return@mapNotNull null
            val kind = row.string("kind")
            if (kind !in listOf("file", "directory") || path.isBlank() || path.length > 1024 ||
                path.any { it.isISOControl() || it == '"' || it == '\\' } ||
                path.startsWith("/") || path.startsWith("~") || Regex("^[A-Za-z]:").containsMatchIn(path) ||
                ".." in path.split('/')) return@mapNotNull null
            FileCandidate(path, kind == "directory")
        }
    }

    private val commandCache = ConcurrentHashMap<String, List<DesktopCommand>>()

    /** 会话可用的斜杠命令；插件不支持时为空。同一会话只问一次电脑。 */
    suspend fun commands(sessionId: String): List<DesktopCommand> {
        commandCache[sessionId]?.let { return it }
        if (_server.value?.supports("commands") != true) return emptyList()
        val data = client.call("commands.list", mapOf("sessionId" to JsonPrimitive(sessionId))).jsonObject
        val list = (data["commands"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val name = item.string("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DesktopCommand(name, item.string("description").orEmpty(), item.string("hint"))
        }
        commandCache[sessionId] = list
        return list
    }

    /** 在电脑上执行一行斜杠命令（不发给模型）；结果同时作为提示行出现在对话里。 */
    suspend fun runCommand(sessionId: String, line: String): DesktopCommandResult {
        val data = client.call("commands.run", mapOf("sessionId" to JsonPrimitive(sessionId), "line" to JsonPrimitive(line)),
            timeoutMs = 5 * 60_000).jsonObject
        return DesktopCommandResult(success = data.string("kind") != "error", text = data.string("text"))
    }

    private val imageCache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 40
    }

    /**
     * 电脑上一张图片附件的 data URL（按附件 id 缓存）。[encodedRef] 是投影里的
     * `dsh-image:` 地址，带着附件引用；插件太旧或取图失败时返回空。
     */
    suspend fun image(encodedRef: String): String? {
        val raw = encodedRef.removePrefix(IMAGE_SCHEME)
        synchronized(imageCache) { imageCache[raw] }?.let { return it }
        val ref = catchUnlessCancelled {
            Json.parseToJsonElement(String(android.util.Base64.decode(raw, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP))) as JsonObject
        }.getOrNull() ?: return null
        val result = catchUnlessCancelled { client.call("attachments.image", mapOf("ref" to ref), timeoutMs = 60_000).jsonObject }.getOrNull() ?: return null
        val media = result.string("mediaType") ?: "image/jpeg"
        val data = result.string("data") ?: return null
        val url = "data:$media;base64,$data"
        synchronized(imageCache) { imageCache[raw] = url }
        return url
    }

    /** 投影里图片附件的地址：`dsh-image:` + 附件引用 JSON 的 URL-safe base64。 */
    fun imageAddress(ref: JsonObject): String =
        IMAGE_SCHEME + android.util.Base64.encodeToString(ref.toString().toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)

    const val IMAGE_SCHEME = "dsh-image:"

    suspend fun cancel(sessionId: String) {
        if (targets[sessionId]?.parentId != null) {
            client.call("subagents.interrupt", mapOf("childSessionId" to JsonPrimitive(sessionId)))
        } else {
            client.call("sessions.cancel", mapOf("sessionId" to JsonPrimitive(sessionId)))
        }
    }

    /**
     * 插队：先在本地把消息挪进对话（与桌面一致显示为已发出），再请电脑执行。
     * [key] 是电脑的队列条目 id；刚发出、电脑还没回执的那条用 `echo-<请求号>`，同样可以操作。
     */
    suspend fun steer(sessionId: String, key: String) {
        val flow = stateFlow(sessionId)
        val request = key.takeIf { it.startsWith(ECHO_PREFIX) }?.removePrefix(ECHO_PREFIX)
        flow.update { if (request != null) it.moveEcho(request, queued = false) else it.markSteering(key) }
        try {
            queueAction(sessionId, key, JsonPrimitive("steer"))
        } catch (error: DesktopBridgeException) {
            // 已经不在队列里：模型已取走，等记录到达即可，不算失败。
            if (error.code == NOT_QUEUED) return
            flow.update { if (request != null) it.moveEcho(request, queued = true) else it.markSteering(key, steering = false) }
            throw error
        }
    }

    /** 取消一条排队中的消息：先从队列条拿掉，电脑拒绝时放回去。 */
    suspend fun removeQueued(sessionId: String, key: String) {
        val flow = stateFlow(sessionId)
        val request = key.takeIf { it.startsWith(ECHO_PREFIX) }?.removePrefix(ECHO_PREFIX)
        val echo = request?.let { id -> flow.value.echoes.firstOrNull { it.requestId == id } }
        val item = if (request == null) flow.value.queue.firstOrNull { it.id == key } else null
        flow.update { if (request != null) it.removeEcho(request) else it.removeQueued(key) }
        try {
            queueAction(sessionId, key, JsonPrimitive("remove"))
        } catch (error: DesktopBridgeException) {
            // 已被模型取走的消息撤不回来：它随后会出现在对话里，这里如实报错。
            if (error.code != NOT_QUEUED) flow.update { state ->
                when {
                    echo != null && state.echoes.none { it.requestId == echo.requestId } -> state.addEcho(echo)
                    item != null -> state.restoreQueued(item)
                    else -> state
                }
            }
            throw error
        }
    }

    /**
     * 一轮改动过的文件（`workspace/changes` 那条的序号）。电脑只在会话打开期间保留摘要，
     * 拿不到时返回空，界面退回用文件工具自己的改动。插件不支持时也返回空。
     */
    suspend fun changesSummary(sessionId: String, seq: Long): DesktopChangesSummary? {
        if (_server.value?.supports("changes") != true) return null
        val data = client.call("changes.summary", mapOf("sessionId" to JsonPrimitive(sessionId), "seq" to JsonPrimitive(seq))).jsonObject
        return DesktopBridgeProtocol.parseChangesSummary(data)
    }

    /** 改动列表里第 [index] 个文件这一轮前后的对比。 */
    suspend fun changesDiff(sessionId: String, seq: Long, index: Int): DesktopFileDiff? {
        if (_server.value?.supports("changes") != true) return null
        val data = client.call("changes.diff", mapOf(
            "sessionId" to JsonPrimitive(sessionId), "seq" to JsonPrimitive(seq), "index" to JsonPrimitive(index),
        ), timeoutMs = 60_000).jsonObject
        return DesktopBridgeProtocol.parseFileDiff(data)
    }

    /** 被截断的工具结果全文（按那条结果的事件序号从电脑的记录里读回来）；插件太旧时为空。 */
    suspend fun toolResultText(sessionId: String, seq: Long): String? {
        if (_server.value?.supports("tool-result") != true) return null
        val params = buildMap<String, JsonElement> {
            putAddress(sessionId)
            put("seq", JsonPrimitive(seq))
        }
        val data = client.call("tools.result", params, timeoutMs = 60_000).jsonObject
        return data.string("text")
    }

    /** 回答末尾推荐卡上的操作（忽略、启用等），和桌面卡片上的按钮一样。 */
    suspend fun actOnCard(sessionId: String, cardId: String, verb: String): DesktopCardResult {
        val data = client.call("actionCards.act", mapOf(
            "sessionId" to JsonPrimitive(sessionId), "cardId" to JsonPrimitive(cardId), "verb" to JsonPrimitive(verb),
        ), timeoutMs = 5 * 60_000).jsonObject
        return DesktopCardResult(status = data.string("status") ?: "refused", reason = data.string("reason"), phase = data.string("phase"))
    }

    /** 电脑的权限预设目录；插件或电脑不支持时为空。 */
    suspend fun permissionCatalog(): DesktopPermissionCatalog? {
        if (_server.value?.supports("permissions") != true) return null
        return DesktopBridgeProtocol.parsePermissionCatalog(client.call("permissions.catalog").jsonObject)
    }

    /** 切换会话的权限预设，返回切换后的当前值；同时先在本地记下，界面不用等推送。 */
    suspend fun setPermission(sessionId: String, preset: String): String {
        val data = client.call("permissions.set", mapOf("sessionId" to JsonPrimitive(sessionId), "preset" to JsonPrimitive(preset))).jsonObject
        val current = data.string("currentValue") ?: preset
        states[sessionId]?.update { it.copy(permission = current) }
        return current
    }

    /** 进入或退出计划模式（等同桌面上的 /plan 与 /plan off），返回电脑的回执文字。 */
    suspend fun setPlan(sessionId: String, active: Boolean): String? {
        val data = client.call("plan.set", mapOf("sessionId" to JsonPrimitive(sessionId), "active" to JsonPrimitive(active))).jsonObject
        if (data.string("kind") == "error") throw DesktopBridgeException("refused", data.string("text").orEmpty())
        return data.string("text")
    }

    /** 目标操作：create / edit 带内容，pause / resume / complete / clear 作用在当前目标上。 */
    suspend fun actOnGoal(sessionId: String, action: String, objective: String? = null): DesktopGoal? {
        val params = buildMap<String, JsonElement> {
            put("sessionId", JsonPrimitive(sessionId))
            put("action", JsonPrimitive(action))
            objective?.let { put("objective", JsonPrimitive(it)) }
        }
        val goal = DesktopBridgeProtocol.parseGoal(client.call("goal.act", params).jsonObject["goal"])
        states[sessionId]?.update { it.copy(goal = goal) }
        return goal
    }

    /** 后台任务的输出：[from] 为空时取最后一段，之后用上次的 next 接着取。 */
    suspend fun jobOutput(sessionId: String, jobId: String, from: Long? = null): DesktopJobOutput {
        val params = buildMap<String, JsonElement> {
            put("sessionId", JsonPrimitive(sessionId))
            put("jobId", JsonPrimitive(jobId))
            from?.let { put("from", JsonPrimitive(it)) }
        }
        return DesktopBridgeProtocol.parseJobOutput(client.call("jobs.output", params).jsonObject)
    }

    /** 停止一个后台任务；已经结束的返回 false。 */
    suspend fun killJob(sessionId: String, jobId: String): Boolean {
        val data = client.call("jobs.kill", mapOf("sessionId" to JsonPrimitive(sessionId), "jobId" to JsonPrimitive(jobId))).jsonObject
        return data.string("result") == "requested"
    }

    /** 新建会话时可选的 Agent 预设；只有一个或插件不支持时为空，界面不显示选择。 */
    suspend fun agentPresets(): List<DesktopAgentPreset> {
        if (_server.value?.supports("presets") != true) return emptyList()
        return DesktopBridgeProtocol.parsePresets(client.call("presets.list").jsonObject)
    }

    fun supports(feature: String): Boolean = _server.value?.supports(feature) == true

    // ---- 电脑工作台（插件 1.0.0，D12） ----

    suspend fun schedules(): DesktopScheduleList = DesktopDeskProtocol.parseScheduleList(client.call("schedule.list").jsonObject)

    suspend fun scheduleHistory(scheduleId: String, before: String? = null): DesktopScheduleHistory {
        val params = buildMap<String, JsonElement> {
            put("scheduleId", JsonPrimitive(scheduleId))
            before?.let { put("before", JsonPrimitive(it)) }
        }
        return DesktopDeskProtocol.parseHistory(client.call("schedule.history", params).jsonObject)
    }

    /** 立刻执行一次；正在执行时电脑回 `busy`。 */
    suspend fun runSchedule(scheduleId: String): DesktopSchedule? = scheduleItem(
        client.call("schedule.run", mapOf("scheduleId" to JsonPrimitive(scheduleId)), timeoutMs = 60_000),
    )

    suspend fun createSchedule(title: String, prompt: String, timing: DesktopScheduleTiming, target: DesktopScheduleTarget?): DesktopSchedule? {
        val params = buildMap<String, JsonElement> {
            put("title", JsonPrimitive(title))
            put("prompt", JsonPrimitive(prompt))
            put("timing", timing.toJson())
            target?.let { put("target", targetJson(it)) }
        }
        return scheduleItem(client.call("schedule.create", params, timeoutMs = 60_000))
    }

    /**
     * 改一个定时任务：标题、提示词、时间、投递目标、暂停与否，只改给了的。
     * [expectedUpdatedAt] 是手机看到的版本，电脑上已改过时回 `conflict`。
     */
    suspend fun editSchedule(
        scheduleId: String,
        expectedUpdatedAt: String?,
        title: String? = null,
        prompt: String? = null,
        timing: DesktopScheduleTiming? = null,
        target: DesktopScheduleTarget? = null,
        active: Boolean? = null,
    ): DesktopSchedule? {
        val patch = buildMap<String, JsonElement> {
            title?.let { put("title", JsonPrimitive(it)) }
            prompt?.let { put("prompt", JsonPrimitive(it)) }
            timing?.let { put("timing", it.toJson()) }
            target?.let { put("target", targetJson(it)) }
            active?.let { put("active", JsonPrimitive(it)) }
        }
        val params = buildMap<String, JsonElement> {
            put("scheduleId", JsonPrimitive(scheduleId))
            put("patch", JsonObject(patch))
            expectedUpdatedAt?.let { put("expectedUpdatedAt", JsonPrimitive(it)) }
        }
        return scheduleItem(client.call("schedule.edit", params, timeoutMs = 60_000))
    }

    suspend fun deleteSchedule(scheduleId: String, expectedUpdatedAt: String?) {
        val params = buildMap<String, JsonElement> {
            put("scheduleId", JsonPrimitive(scheduleId))
            expectedUpdatedAt?.let { put("expectedUpdatedAt", JsonPrimitive(it)) }
        }
        client.call("schedule.delete", params, timeoutMs = 60_000)
    }

    private fun scheduleItem(data: JsonElement): DesktopSchedule? =
        (data.jsonObject["item"] as? JsonObject)?.let(DesktopDeskProtocol::parseSchedule)

    private fun targetJson(target: DesktopScheduleTarget): JsonObject = JsonObject(buildMap {
        put("kind", JsonPrimitive(target.kind))
        target.sessionId?.let { put("sessionId", JsonPrimitive(it)) }
        target.cwd?.let { put("cwd", JsonPrimitive(it)) }
        target.agentPreset?.let { put("agentPreset", JsonPrimitive(it)) }
    })

    /** 开关会话的 Agent Team；看板随后由 `team` 投影推回。 */
    suspend fun setTeam(sessionId: String, enabled: Boolean) {
        client.call("team.set", mapOf("sessionId" to JsonPrimitive(sessionId), "enabled" to JsonPrimitive(enabled)), timeoutMs = 60_000)
        states[sessionId]?.update { state -> state.copy(team = (state.team ?: DesktopTeamBoard(enabled, emptyList())).copy(enabled = enabled)) }
    }

    /** 每轮耗时账本，最多 12 轮，新的在前；[beforeSeq] 是上一页的 `nextBefore`。 */
    suspend fun ledger(sessionId: String, beforeSeq: Long? = null): DesktopLedgerPage {
        val params = buildMap<String, JsonElement> {
            putAddress(sessionId)
            beforeSeq?.let { put("beforeSeq", JsonPrimitive(it)) }
        }
        return DesktopDeskProtocol.parseLedger(client.call("stats.turns", params, timeoutMs = 60_000).jsonObject)
    }

    suspend fun listDirectory(sessionId: String, path: String): DesktopDirectory =
        DesktopDeskProtocol.parseDirectory(
            client.call("workspace.list", mapOf("sessionId" to JsonPrimitive(sessionId), "path" to JsonPrimitive(path))).jsonObject,
        )

    /** 文本文件的一页（最多 2000 行），[offset] 是起始行（1 起）。 */
    suspend fun readText(sessionId: String, path: String, offset: Int = 1): DesktopTextPage =
        DesktopDeskProtocol.parseTextPage(client.call("workspace.read", mapOf(
            "sessionId" to JsonPrimitive(sessionId), "path" to JsonPrimitive(path), "offset" to JsonPrimitive(offset),
        ), timeoutMs = 60_000).jsonObject)

    /** 整个文件的字节（图片、PDF 预览用，电脑限 8MB）。 */
    suspend fun readBytes(sessionId: String, path: String): ByteArray {
        val data = client.call("workspace.bytes", mapOf("sessionId" to JsonPrimitive(sessionId), "path" to JsonPrimitive(path)), timeoutMs = 120_000).jsonObject
        return android.util.Base64.decode(data.string("data").orEmpty(), android.util.Base64.DEFAULT)
    }

    suspend fun searchFiles(sessionId: String, query: String): Pair<List<DesktopSearchMatch>, Boolean> =
        DesktopDeskProtocol.parseSearch(
            client.call("workspace.search", mapOf("sessionId" to JsonPrimitive(sessionId), "query" to JsonPrimitive(query)), timeoutMs = 60_000).jsonObject,
        )

    /** 主会话下的子代理目录（状态、用量、耗时），与桌面页头的子代理菜单同源。 */
    suspend fun subagentDirectory(sessionId: String): List<DesktopSubagent> {
        val data = client.call("sessions.subagents", mapOf("sessionId" to JsonPrimitive(sessionId))).jsonObject
        return (data["children"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseSubagent) }
    }

    private suspend fun queueAction(sessionId: String, key: String, action: JsonElement) {
        val target = if (key.startsWith(ECHO_PREFIX)) "requestId" to JsonPrimitive(key.removePrefix(ECHO_PREFIX)) else "itemId" to JsonPrimitive(key)
        client.call("sessions.queue", mapOf("sessionId" to JsonPrimitive(sessionId), target, "action" to action))
    }

    suspend fun loadOlder(sessionId: String) {
        val flow = stateFlow(sessionId)
        val current = flow.value
        val before = current.olderCursor ?: return
        if (current.loadingOlder || !current.hasMore) return
        flow.update { it.copy(loadingOlder = true, olderFailed = false) }
        try {
            val params = buildMap<String, JsonElement> {
                putAddress(sessionId)
                put("beforeSeq", JsonPrimitive(before))
            }
            // 长会话一页可能有几 MB（工具结果），走中转要慢一些，给足时间。
            val data = client.call("sessions.older", params, timeoutMs = 60_000).jsonObject
            val items = DesktopBridgeProtocol.parseItems(data["items"])
            val pageStart = data.long("firstSeq")
            // 没有往前推进（空页，或最早一条不早于这次的起点）就算到头了，免得原地反复取同一页。
            val progressed = if (pageStart != null) pageStart < before else items.any { it.seq < before }
            flow.update { it.prependOlder(items, data.bool("hasMore") == true && progressed, pageStart) }
        } catch (error: kotlinx.coroutines.CancellationException) {
            flow.update { it.copy(loadingOlder = false) }
            throw error
        } catch (error: Exception) {
            io.github.mangi.eta.core.AndroidAgentLogger.warn("Desktop older history failed: ${error.javaClass.simpleName}")
            flow.update { it.copy(loadingOlder = false, olderFailed = true) }
        }
    }

    suspend fun selectModel(sessionId: String, provider: String, model: String, reasoningEffort: String?) {
        val params = buildMap<String, JsonElement> {
            put("sessionId", JsonPrimitive(sessionId))
            put("provider", JsonPrimitive(provider))
            put("model", JsonPrimitive(model))
            reasoningEffort?.let { put("reasoningEffort", JsonPrimitive(it)) }
        }
        client.call("sessions.selectModel", params)
        stateFlow(sessionId).update { it.copy(model = DesktopModelSelection(provider, model, reasoningEffort)) }
    }

    suspend fun answerApproval(approvalId: String, allow: Boolean) {
        client.call(
            "approval.answer",
            mapOf("approvalId" to JsonPrimitive(approvalId), "outcome" to JsonPrimitive(if (allow) "allowed-once" else "rejected")),
        )
        _approvals.update { list -> list.filterNot { it.id == approvalId } }
    }

    /** 回答一个正在等待的提问；未作答的问题按跳过处理。 */
    suspend fun answerQuestion(questionId: String, answers: List<DesktopQuestionAnswer>): Boolean {
        val data = client.call(
            "question.answer",
            mapOf("questionId" to JsonPrimitive(questionId), "answers" to DesktopBridgeProtocol.answersJson(answers)),
        ).jsonObject
        _questions.update { list -> list.filterNot { it.id == questionId } }
        return data.bool("accepted") == true
    }

    /** 回答已转为「稍后回答」的限时提问：答案会作为一条新消息送给 Agent。 */
    suspend fun replyQuestion(sessionId: String, callId: String, answers: List<DesktopQuestionAnswer>): Boolean {
        val data = client.call(
            "question.reply",
            mapOf(
                "sessionId" to JsonPrimitive(sessionId),
                "callId" to JsonPrimitive(callId),
                "answers" to DesktopBridgeProtocol.answersJson(answers),
            ),
        ).jsonObject
        return data.bool("accepted") == true
    }

    suspend fun setArchived(sessionId: String, archived: Boolean) =
        setFlag(sessionId, if (archived) "sessions.archive" else "sessions.unarchive")

    suspend fun setPinned(sessionId: String, pinned: Boolean) =
        setFlag(sessionId, if (pinned) "sessions.pin" else "sessions.unpin")

    private suspend fun setFlag(sessionId: String, op: String) {
        val data = client.call(op, mapOf("sessionId" to JsonPrimitive(sessionId))).jsonObject
        applyFlags(sessionId, data.bool("archived") == true, data.bool("pinned") == true)
    }

    suspend fun rename(sessionId: String, title: String) {
        client.call("sessions.rename", mapOf("sessionId" to JsonPrimitive(sessionId), "title" to JsonPrimitive(title)))
        updateRow(sessionId) { it.copy(title = title) }
        stateFlow(sessionId).update { it.copy(title = title) }
    }

    /** 搜索电脑上的会话内容；返回 (sessionId, 片段)。 */
    suspend fun search(query: String): List<Pair<String, String>> {
        val data = client.call("sessions.search", mapOf("query" to JsonPrimitive(query))).jsonObject
        return (data["items"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.string("sessionId") ?: return@mapNotNull null
            id to item.string("snippet").orEmpty()
        }
    }

    private fun applyFlags(sessionId: String, archived: Boolean, pinned: Boolean) =
        updateRow(sessionId) { it.copy(archived = archived, pinned = pinned) }

    // ---- 推送分发 ----------------------------------------------------------

    private suspend fun onConnected(hello: JsonObject) {
        _approvals.value = (hello["approvals"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseApproval) }
        _questions.value = (hello["questions"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseQuestion) }
        _server.value = DesktopBridgeProtocol.parseServerInfo(hello)
        readingLive = false
        (hello["reading"] as? JsonArray)?.let { applyReading(DesktopBridgeProtocol.parseReading(it), baseline = true) }
        unknownSeen.clear()
        if (!background) for (sessionId in followed.keys) sendFollow(sessionId)
        refreshSessions()
        refreshCatalog()
    }

    private fun dispatch(push: JsonObject) {
        val type = push.string("t") ?: return
        val sessionId = push.string("sessionId")
        when (type) {
            "snapshot", "item", "live", "projection", "follow-error", "jobs" -> {
                sessionId?.let { id -> states[id]?.update { it.reduce(push) } }
                // 标题变化对所有会话推送（不只是正在看的），列表里的自动标题和改名靠它跟上。
                if (type == "projection") push.string("title")?.let { title ->
                    updateRow(sessionId) { it.copy(title = title) }
                    healIfUnknown(sessionId)
                }
            }
            "follow-end" -> sessionId?.takeIf { followed.containsKey(it) }?.let { id -> scope.launch { delay(500); sendFollow(id) } }
            "status" -> {
                val running = push.bool("running") == true
                val subagents = push.int("subagentsRunning") ?: 0
                // 父会话这一轮结束、子代理还在后台跑：不算做完（插件 1.1.0），和电脑上一样继续转圈。
                val busy = running || subagents > 0
                // 电脑共享已读记录时以它为准（「reading」推送），这里不再自己猜。
                if (sessionId != null && !readingLive) {
                    val wasBusy = _sessions.value.rows.firstOrNull { it.id == sessionId }?.busy == true
                    if (busy) _unread.update { it - sessionId }
                    else if (wasBusy && !(isFollowing(sessionId) && !background)) _unread.update { it + sessionId }
                }
                sessionId?.let { id -> states[id]?.update { it.reduce(push) } }
                updateRow(sessionId) { it.copy(running = running, subagentsRunning = subagents) }
                sessionId?.let { id -> _touched.update { it + (id to System.currentTimeMillis()) } }
                healIfUnknown(sessionId)
            }
            "activity" -> {
                updateRow(sessionId) { it.copy(updatedAt = push.long("updatedAt") ?: it.updatedAt, blank = false) }
                healIfUnknown(sessionId)
            }
            "reading" -> applyReading(DesktopBridgeProtocol.parseReading(push["items"]), baseline = push.bool("baseline") == true)
            "workspaces" -> applyWorkspaces(push)
            "session" -> (push["session"] as? JsonObject)?.let(DesktopBridgeProtocol::parseSessionRow)?.let(::upsertRow)
            "approval" -> (push["approval"] as? JsonObject)?.let(DesktopBridgeProtocol::parseApproval)?.let { approval ->
                _approvals.update { list -> list.filterNot { it.id == approval.id } + approval }
            }
            "approval-done" -> push.string("approvalId")?.let { id -> _approvals.update { list -> list.filterNot { it.id == id } } }
            "question" -> (push["question"] as? JsonObject)?.let(DesktopBridgeProtocol::parseQuestion)?.let { question ->
                _questions.update { list -> list.filterNot { it.id == question.id } + question }
            }
            "question-done" -> push.string("questionId")?.let { id -> _questions.update { list -> list.filterNot { it.id == id } } }
            "turn" -> DesktopBridgeProtocol.parseTurn(push)?.let { turn ->
                _touched.update { it + (turn.sessionId to System.currentTimeMillis()) }
                _turns.tryEmit(turn)
            }
            "error" -> if (sessionId != null) _errors.tryEmit(sessionId to push.string("message").orEmpty())
            "tunnel" -> _server.value = _server.value?.copy(tunnel = DesktopBridgeProtocol.parseTunnel(push))
            "schedule" -> _scheduleChanges.update { it + 1 }
            "session-flags" -> sessionId?.let { applyFlags(it, push.bool("archived") == true, push.bool("pinned") == true) }
            // 插件 0.7.0：电脑上关闭或卸下了这个会话。它一定不在跑了；是否已删除交给稍后的列表刷新判断。
            "session-removed" -> if (sessionId != null) {
                states[sessionId]?.update { it.copy(running = false, live = null, pendingCommitSeq = null, handoff = emptyList()) }
                updateRow(sessionId) { it.copy(running = false) }
                scheduleRemovedRefresh()
            }
        }
    }

    private var removedRefreshJob: Job? = null

    /** 一次关闭多个会话时合并成一次列表刷新。 */
    private fun scheduleRemovedRefresh() {
        if (removedRefreshJob?.isActive == true) return
        removedRefreshJob = scope.launch {
            delay(HEAL_DELAY_MS)
            if (client.isConnected) refreshSessions()
        }
    }

    /**
     * 电脑上的工作区登记变了（新建、改名、排序、会话归属、归档、置顶）：整份替换。
     * 会话行的工作区、归档和置顶都以这份为准，所以电脑上做的整理手机立即跟上。
     */
    private fun applyWorkspaces(push: JsonObject) {
        val entries = (push["workspaces"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val workspaces = entries.mapNotNull(DesktopBridgeProtocol::parseWorkspace)
        val membership = HashMap<String, String>()
        for (entry in entries) {
            val id = entry.string("id") ?: continue
            for (sessionId in entry.strings("sessionIds")) membership.putIfAbsent(sessionId, id)
        }
        val archived = push.strings("archived").toHashSet()
        val pinned = push.strings("pinned").toHashSet()
        _sessions.update { state ->
            state.copy(
                workspaces = workspaces,
                rows = state.rows.map { row ->
                    val isArchived = row.id in archived
                    val next = row.copy(workspaceId = membership[row.id], archived = isArchived, pinned = !isArchived && row.id in pinned)
                    if (next == row) row else next
                },
            )
        }
    }

    private val unknownSeen: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var healJob: Job? = null

    /**
     * 推送提到了列表里没有的会话：说明漏了它的「新增」（例如断线期间创建），稍后整体刷新一次。
     * 每个陌生会话每次连接只触发一次，电脑上确实没有的会话不会引起反复刷新。
     */
    private fun healIfUnknown(sessionId: String?) {
        sessionId ?: return
        val state = _sessions.value
        if (!state.loaded || state.rows.any { it.id == sessionId }) return
        if (targets[sessionId]?.parentId != null || !unknownSeen.add(sessionId)) return
        if (healJob?.isActive == true) return
        healJob = scope.launch {
            delay(HEAL_DELAY_MS)
            if (client.isConnected) refreshSessions()
        }
    }

    private fun updateRow(sessionId: String?, transform: (DesktopSessionRow) -> DesktopSessionRow) {
        sessionId ?: return
        _sessions.update { state ->
            if (state.rows.none { it.id == sessionId }) state
            else state.copy(rows = state.rows.map { if (it.id == sessionId) transform(it) else it })
        }
    }

    private fun upsertRow(row: DesktopSessionRow) {
        _sessions.update { state ->
            val existing = state.rows.firstOrNull { it.id == row.id }
            val merged = if (existing == null) row else row.copy(
                title = row.title ?: existing.title,
                workspaceId = row.workspaceId ?: existing.workspaceId,
                pinned = existing.pinned,
                archived = existing.archived,
            )
            state.copy(rows = listOf(merged) + state.rows.filterNot { it.id == row.id })
        }
    }

    /** 上次的会话列表：冷启动时先显示，连上电脑后立即被真实列表替换。 */
    private fun loadCachedSessions() {
        val file = cacheFile ?: return
        val data = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return
        val rows = (data["sessions"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseSessionRow) }
            // 缓存只恢复列表，主任务和子任务都等电脑重新确认，避免重开时闪过已完成的岛。
            .map { it.copy(running = false, subagentsRunning = 0) }
        val workspaces = (data["workspaces"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(DesktopBridgeProtocol::parseWorkspace) }
        if (rows.isNotEmpty()) _sessions.value = DesktopSessionsState(rows = rows, workspaces = workspaces, loaded = true, cached = true)
    }

    private fun saveCachedSessions(data: JsonObject) {
        val file = cacheFile ?: return
        scope.launch(Dispatchers.IO) { runCatching { file.writeText(data.toString()) } }
    }

    /** 只保留正在看的会话和最近几个缓存，控制内存。 */
    private fun trimCache() {
        if (states.size <= MAX_CACHED_SESSIONS) return
        states.keys.filterNot { followed.containsKey(it) }.take(states.size - MAX_CACHED_SESSIONS).forEach(states::remove)
    }

    // ---- 网络切换 ----------------------------------------------------------

    private fun registerNetworkCallback(context: Context) {
        if (networkCallback != null) return
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null

            override fun onAvailable(network: Network) {
                val previous = current
                current = network
                // 默认网络换了（Wi-Fi ↔ 蜂窝），旧 TCP 连接基本已失效：立刻重连而不是等 ping 超时。
                if (previous != null && previous != network) client.reconnectNow(dropCurrent = true)
                else if (!client.isConnected) client.reconnectNow(dropCurrent = false)
            }

            override fun onLost(network: Network) {
                if (current == network) current = null
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }.onSuccess {
            connectivity = manager
            networkCallback = callback
        }
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        runCatching { connectivity?.unregisterNetworkCallback(callback) }
        networkCallback = null
    }

    private const val IDLE_DISCONNECT_MS = 45_000L
    private const val FOREGROUND_HEARTBEAT_MS = 15_000L
    private const val BACKGROUND_HEARTBEAT_MS = 60_000L
    private const val SESSIONS_CACHE = "desktop-sessions.json"
    private const val MAX_CACHED_SESSIONS = 8
    private const val HEAL_DELAY_MS = 1_500L
    /** 队列条里「刚发出、电脑还没回执」的条目 id 前缀，见 [DesktopSessionState.visibleQueue]。 */
    const val ECHO_PREFIX = "echo-"
    /** 电脑端返回的错误码：这条消息已不在队列里（已被取走或已取消）。 */
    const val NOT_QUEUED = "not-queued"
}

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

private fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
