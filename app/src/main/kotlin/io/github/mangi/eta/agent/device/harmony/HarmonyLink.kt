package io.github.mangi.eta.agent.device.harmony

import android.content.Context
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.model.AgentHttpClient
import io.github.mangi.eta.agent.remote.DesktopBridgeConfig
import io.github.mangi.eta.agent.remote.DesktopBridgeConfigStore
import io.github.mangi.eta.agent.remote.pinnedTo
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * 纯血鸿蒙上的「高权限通道」：PANG 在卓易通里连手机自己的 hdc 调试服务，拿到鸿蒙的 shell，用它看屏幕、点按、打字、开应用。
 * 安卓的无线调试（[io.github.mangi.eta.agent.device.adb.WirelessAdb]）在鸿蒙上不存在，这是对应的东西。
 *
 * 只连这台手机；第一次会弹「是否信任」，由用户点。鸿蒙重启、关掉无线调试后就断了，要重新打开。
 *
 * 先直接连。卓易通把应用关在单独的网络里时（用户真机，2026-12-26：地址端口都对，马上被拒绝），
 * 改由同一个 Wi-Fi 下的电脑转接，见 [RelayPipe]。
 */
internal object HarmonyLink {
    enum class Phase { IDLE, SEARCHING, CONNECTING, TRUST, CHECKING, READY, FAILED }
    enum class Problem {
        PORT_NOT_FOUND, REFUSED, DENIED, TIMEOUT, FAILED,
        /** PANG 和手机不在一个网络里，又没有配过电脑。 */
        ISOLATED,
        /** 要请电脑转接：电脑没开、插件太旧、电脑也连不到手机。 */
        DESKTOP_OFFLINE, DESKTOP_OLD, DESKTOP_ELSEWHERE,
    }

    /** 连上以后逐项试一遍的结果；[detail] 是看到了什么（几个控件、多大的图），不含屏幕内容。 */
    data class Check(val id: String, val ok: Boolean, val detail: String)

    data class State(
        val phase: Phase = Phase.IDLE,
        val problem: Problem? = null,
        val detail: String = "",
        val endpoint: String = "",
        val checks: List<Check> = emptyList(),
        /** 经电脑转接。 */
        val viaDesktop: Boolean = false,
    ) {
        val busy: Boolean get() = phase in setOf(Phase.SEARCHING, Phase.CONNECTING, Phase.TRUST, Phase.CHECKING)
    }

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState
    private val connecting = AtomicBoolean(false)
    private val lock = Any()
    @Volatile private var connection: HdcConnection? = null
    @Volatile private var lastUsedAt = 0L
    private val screen = HarmonyScreen(::run)

    @androidx.annotation.VisibleForTesting
    @Volatile internal var keyForTest: HdcKey? = null
    @androidx.annotation.VisibleForTesting
    @Volatile internal var findPort: () -> HdcEndpoint? = { HdcDiscovery.find() }
    @androidx.annotation.VisibleForTesting
    @Volatile internal var desktop: (Context) -> DesktopBridgeConfig? = ::savedDesktop
    @androidx.annotation.VisibleForTesting
    @Volatile internal var ownHosts: () -> List<String> = HdcDiscovery::localHosts
    @androidx.annotation.VisibleForTesting
    @Volatile internal var outsideHosts: (Context) -> List<String> = HdcDiscovery::outsideHosts
    @androidx.annotation.VisibleForTesting
    @Volatile internal var nobodyListens: (Int) -> Boolean = HdcDiscovery::nobodyListens

    private fun savedDesktop(context: Context): DesktopBridgeConfig? =
        runCatching { DesktopBridgeConfigStore(context).load() }.getOrNull()?.takeIf { it.isComplete }

    /** 连着的时候才有。 */
    fun screen(): HarmonyScreen? = screen.takeIf { connection?.usable == true }

    /** 以前连上过：断了也能自己重连，工具照样给模型用。 */
    fun paired(context: Context): Boolean = HarmonyContainer.active(context) && Prefs.harmonyLinkEndpoint().isNotEmpty()

    /** 界面上点「连接」。[address] 是手填的端口或 IP:端口，空的就自动找。已经在连时返回 false。 */
    fun connect(context: Context, address: String = ""): Boolean {
        if (!connecting.compareAndSet(false, true)) return false
        val app = context.applicationContext
        mutableState.value = State(Phase.SEARCHING)
        thread(name = "harmony-link", isDaemon = true) {
            try {
                if (synchronized(lock) { open(app, address, TRUST_BY_HAND_MS) }) {
                    mutableState.value = mutableState.value.copy(phase = Phase.CHECKING)
                    val checks = check()
                    mutableState.value = mutableState.value.let {
                        if (connection?.usable == true) it.copy(phase = Phase.READY, checks = checks)
                        else it.copy(phase = Phase.FAILED, problem = Problem.FAILED, checks = checks)
                    }
                }
            } finally { connecting.set(false) }
        }
        return true
    }

    /** 不再用这条通道：断开并忘掉地址。手机那边的信任要在鸿蒙的开发者选项里撤销。 */
    fun forget() {
        connection?.close()
        connection = null
        Prefs.setHarmonyLink("", viaDesktop = false)
        mutableState.value = State()
    }

    /** 操作屏幕之前调（后台线程）：连着就用，断了就用上次的地址重连，端口变了就再找一次。 */
    fun ensure(context: Context): Boolean = synchronized(lock) {
        val current = connection
        if (current?.usable == true) {
            // 放了一会儿的连接可能已经被手机收掉，先探一下，别让点按发到断掉的连接上。
            if (System.nanoTime() - lastUsedAt < IDLE_PROBE_NS) return true
            if (runCatching { run("true", PROBE_TIMEOUT_MS).exitCode == 0 }.getOrDefault(false)) return true
        }
        if (!paired(context)) return false
        open(context.applicationContext, Prefs.harmonyLinkEndpoint(), TRUST_IN_TASK_MS)
    }

    /** 一次没连成。[final]：手机明确说不，或者等人点「信任」超时，换条路也一样，别再弹第二次。 */
    private class Failure(val problem: Problem, val detail: String, val endpoint: String, val viaDesktop: Boolean, val final: Boolean = false)

    private fun open(context: Context, address: String, trustTimeoutMs: Int): Boolean {
        connection?.close()
        connection = null
        val given = HdcEndpoint.parse(address)
        val key = keyForTest ?: HdcKey.loadOrCreate(context)
        val direct = { openDirect(context, given, key, trustTimeoutMs) }
        val desktop = { openViaDesktop(context, given, key, trustTimeoutMs) }
        // 上次就是电脑转接的，先走那条；电脑这会儿不在再试直接连。
        val failures = ArrayList<Failure>()
        for (route in if (Prefs.harmonyLinkViaDesktop()) listOf(desktop, direct) else listOf(direct, desktop)) {
            failures += route()
            if (connection != null) return true
            if (failures.any { it.final }) break
        }
        // 两条路都不通时说电脑那边的原因：配了电脑的人，能动手改的是那一头。
        val shown = failures.firstOrNull { it.final } ?: failures.firstOrNull { it.viaDesktop } ?: failures.first()
        mutableState.value = State(Phase.FAILED, shown.problem, shown.detail, shown.endpoint, viaDesktop = shown.viaDesktop)
        return false
    }

    /** 直接连。返回没连成的原因，连上了就是空的。 */
    private fun openDirect(context: Context, given: HdcEndpoint?, key: HdcKey, trustTimeoutMs: Int): List<Failure> {
        val outside = outsideHosts(context)
        val failures = LinkedHashMap<HdcEndpoint, Failure>()
        // 无线调试页上写的是 Wi-Fi 地址，从卓易通里连它连到的是容器自己。所以填了完整地址，也要把这台手机的其他地址试一遍。
        fun spread(endpoint: HdcEndpoint) = (listOf(endpoint.host) + ownHosts() + outside).filter { it.isNotEmpty() }.distinct().map { HdcEndpoint(it, endpoint.port) }
        // 手填的（或上次的）先试，不行再问手机现在开在哪个端口。
        for (candidates in sequenceOf({ given?.let(::spread).orEmpty() }, { findPort()?.let(::listOf).orEmpty() })) {
            for (endpoint in candidates()) {
                if (endpoint in failures) continue
                val timeout = if (endpoint.host in outside) OUTSIDE_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                val failure = tryOnce(endpoint.toString(), viaDesktop = false, key, trustTimeoutMs) {
                    DirectPipe(endpoint.host, endpoint.port, timeout) to endpoint.toString()
                } ?: return emptyList()
                failures[endpoint] = failure
                if (failure.final) return listOf(failure)
            }
        }
        if (failures.isEmpty()) return listOf(Failure(Problem.PORT_NOT_FOUND, "", "", viaDesktop = false))
        // 有一处连上了又断，比「连不上」更说明问题。
        failures.values.firstOrNull { it.problem == Problem.FAILED }?.let { return listOf(it) }
        val shown = failures.entries.first()
        // 手机那一侧直接拒绝：走得通，是端口不对。没有一个地址走得通、这边又没人在听：PANG 被隔开了。
        val refusedOutside = failures.any { (endpoint, failure) -> endpoint.host in outside && failure.problem == Problem.REFUSED }
        val problem = when {
            refusedOutside -> Problem.REFUSED
            shown.value.problem == Problem.REFUSED && nobodyListens(shown.key.port) -> Problem.ISOLATED
            else -> shown.value.problem
        }
        return listOf(Failure(problem, failures.keys.joinToString(" · "), shown.value.endpoint, viaDesktop = false))
    }

    /** 请电脑转接。没配过电脑时什么都不做。 */
    private fun openViaDesktop(context: Context, given: HdcEndpoint?, key: HdcKey, trustTimeoutMs: Int): List<Failure> {
        val config = desktop(context) ?: return emptyList()
        val url = config.webSocketUrl?.let { it.removeSuffix("/v1/ws") + "/v1/hdc" } ?: return emptyList()
        // 电脑要的是手机在 Wi-Fi 里的地址；没填、或者上次连的是只有卓易通里才认得的地址，就用 PANG 自己看到的，卓易通里两者一样。
        val host = given?.host?.takeIf { it.isNotEmpty() && !it.startsWith("127.") && it !in outsideHosts(context) } ?: ownHosts().firstOrNull { !it.startsWith("127.") }
            ?: return listOf(Failure(Problem.PORT_NOT_FOUND, "", "", viaDesktop = true))
        val http = AgentHttpClient.client.newBuilder().pinnedTo(config.pin).build()
        val failures = ArrayList<Failure>()
        // 端口可能已经变了：填的（或上次的）不通，就让电脑去问手机。
        for (target in listOfNotNull(given?.let { "$host:${it.port}" }, host)) {
            val failure = tryOnce(target, viaDesktop = true, key, trustTimeoutMs) {
                RelayPipe(http, url, config.token, target).let { pipe -> pipe to (pipe.port?.let { "$host:$it" } ?: target) }
            } ?: return emptyList()
            failures += failure
            if (failure.final || failure.problem == Problem.DESKTOP_OLD || failure.problem == Problem.DESKTOP_OFFLINE) break
        }
        // 填的端口没连上、再问又问不到：前一个原因更有用。
        return listOf(failures.lastOrNull { it.problem != Problem.PORT_NOT_FOUND } ?: failures.first())
    }

    /** 连一次。[connect] 给出字节流和实际连上的地址；成功返回 null 并记下地址，失败返回原因。 */
    private fun tryOnce(target: String, viaDesktop: Boolean, key: HdcKey, trustTimeoutMs: Int, connect: () -> Pair<HdcPipe, String>): Failure? {
        var reached = target
        var asked = false
        mutableState.value = State(Phase.CONNECTING, endpoint = target, viaDesktop = viaDesktop)
        return try {
            connection = HdcConnection.open(target, key, trustTimeoutMs, onTrustNeeded = {
                asked = true
                mutableState.value = State(Phase.TRUST, endpoint = reached, viaDesktop = viaDesktop)
            }) { connect().also { reached = it.second }.first }
            lastUsedAt = System.nanoTime()
            Prefs.setHarmonyLink(reached, viaDesktop)
            mutableState.value = State(Phase.READY, endpoint = reached, viaDesktop = viaDesktop)
            AndroidAgentLogger.info("Harmony link outcome=connected desktop=$viaDesktop")
            null
        } catch (error: Exception) {
            val problem = problemOf(error)
            AndroidAgentLogger.warn("Harmony link outcome=failed desktop=$viaDesktop problem=$problem type=${error.javaClass.simpleName}")
            Failure(problem, error.message.orEmpty().take(200), reached, viaDesktop, final = problem == Problem.DENIED || asked && problem == Problem.TIMEOUT)
        }
    }

    private fun problemOf(error: Exception) = when (error) {
        is HdcDeniedException -> Problem.DENIED
        is RelayException -> when (error.status) {
            404 -> Problem.DESKTOP_OLD
            424 -> Problem.DESKTOP_ELSEWHERE
            428 -> Problem.PORT_NOT_FOUND
            else -> Problem.DESKTOP_OFFLINE
        }
        is ConnectException, is NoRouteToHostException -> Problem.REFUSED
        is SocketTimeoutException -> Problem.TIMEOUT
        else -> Problem.FAILED
    }

    private fun run(command: String, timeoutMs: Int): HdcOutput {
        val current = connection ?: return HdcOutput(null, ByteArray(0))
        return try {
            current.run(command, timeoutMs)
        } catch (error: IOException) {
            AndroidAgentLogger.warn("Harmony link command failed type=${error.javaClass.simpleName}")
            HdcOutput(null, ByteArray(0))
        } finally {
            lastUsedAt = System.nanoTime()
            if (!current.usable) mutableState.value = mutableState.value.copy(phase = Phase.FAILED, problem = Problem.FAILED)
        }
    }

    /** 逐项试：看得到什么就说什么，不替用户点任何东西。 */
    private fun check(): List<Check> = listOf(
        check("system") { screen.systemVersion().let { it.isNotBlank() to it } },
        check("screenshot") { screen.screenshot().let { shot -> (shot != null) to (shot?.let { "${it.size / 1024} KB" } ?: screen.lastProblem) } },
        check("layout") {
            val layout = screen.layout(120)
            (layout?.nodes?.isNotEmpty() == true) to (layout?.let { "${it.nodes.size} · ${it.size?.first ?: 0}×${it.size?.second ?: 0}" } ?: screen.lastProblem)
        },
        check("input") { run("uitest --version", 5_000).let { (it.exitCode == 0) to it.text.lineSequence().firstOrNull().orEmpty().take(40) } },
        check("apps") { screen.bundles().size.let { (it > 0) to it.toString() } },
    )

    private fun check(id: String, body: () -> Pair<Boolean, String>): Check =
        runCatching(body).fold({ Check(id, it.first, it.second) }, { Check(id, false, it.javaClass.simpleName) })

    /** 诊断报告里的一段：走到哪一步、哪几项能用。不含屏幕内容和应用名单。 */
    fun snapshot(context: Context): JSONObject {
        val now = mutableState.value
        return JSONObject().put("paired", paired(context)).put("connected", connection?.usable == true)
            .put("phase", now.phase.name).put("problem", now.problem?.name ?: JSONObject.NULL).put("detail", now.detail).put("viaDesktop", now.viaDesktop)
            .put("ownHosts", JSONArray(ownHosts())).put("outsideHosts", JSONArray(outsideHosts(context)))
            .put("checks", JSONArray(now.checks.map { JSONObject().put("id", it.id).put("ok", it.ok).put("detail", it.detail) }))
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTest() {
        forget()
        keyForTest = null
        findPort = { HdcDiscovery.find() }
        desktop = ::savedDesktop
        ownHosts = HdcDiscovery::localHosts
        outsideHosts = HdcDiscovery::outsideHosts
        nobodyListens = HdcDiscovery::nobodyListens
    }

    private const val CONNECT_TIMEOUT_MS = 2_500
    /** 猜的地址不等太久：路由器一般马上拒绝，不理人的也别让用户干等。 */
    private const val OUTSIDE_TIMEOUT_MS = 1_200
    private const val TRUST_BY_HAND_MS = 60_000
    private const val TRUST_IN_TASK_MS = 20_000
    private const val PROBE_TIMEOUT_MS = 2_500
    private const val IDLE_PROBE_NS = 5_000_000_000L
}
