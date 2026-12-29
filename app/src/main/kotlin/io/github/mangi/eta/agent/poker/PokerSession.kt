package io.github.mangi.eta.agent.poker

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import com.eta.shadow.Engine
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal enum class PokerPhase { IDLE, OPENING, PLAYING }

internal data class PokerState(
    val phase: PokerPhase = PokerPhase.IDLE,
    /** 出牌用的模型名；没设默认模型是 null，由本机顶着打。 */
    val model: String? = null,
    val score: PokerScore = PokerScore(),
    /** 上次为什么停下；自己点的停止是 null。 */
    val trouble: PokerTrouble? = null,
    /** 引擎给的具体原因，只在本机显示。 */
    val detail: String = "",
    /** 最近看到的牌桌小图。打不下去时留着最后一张，自己点停止就清掉。 */
    val picture: Bitmap? = null,
)

/** 德州模式全 App 只有一桌。页面看 [state]，真正打牌在 [PokerService] 里。 */
internal object PokerSession {
    const val GAME = "net.pokerth.PokerTH_QML"
    private val mutable = MutableStateFlow(PokerState())
    val state: StateFlow<PokerState> = mutable.asStateFlow()

    /** 看一眼默认模型是哪个。打牌途中不换，免得页面写的和正在用的对不上。 */
    suspend fun refresh() {
        val name = model()?.model
        mutable.update { if (it.phase == PokerPhase.IDLE) it.copy(model = name) else it }
    }

    private suspend fun model(): AgentModelClient.ModelConfig? = try {
        RuntimeConfigRepository.currentRuntimeConfig()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        AndroidAgentLogger.warn("poker model unavailable: type=${failure.safeLogType()}")
        null
    }

    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(GAME, 0) }.isSuccess

    fun start(context: Context) {
        if (state.value.phase != PokerPhase.IDLE) return
        if (!installed(context)) { stopped(PokerTrouble.NOT_INSTALLED); return }
        mutable.update { it.copy(phase = PokerPhase.OPENING, score = PokerScore(), trouble = null, detail = "", picture = null) }
        if (!PokerService.start(context)) stopped(PokerTrouble.NO_BACKGROUND)
    }

    fun stop() = PokerService.stop()

    /** 打到被停下或打不下去为止；不管怎么结束，都会还掉后台屏、恢复这款游戏的网络。 */
    suspend fun play(context: Context, open: (Context) -> EnginePokerScreen = EnginePokerScreen::open) {
        var trouble: PokerStopped? = null
        try {
            if (Engine.ensureRunningBounded(context, ENGINE_WAIT_MS) != Engine.UP)
                throw PokerStopped(PokerTrouble.NO_BACKGROUND, Engine.reasonHint())
            val config = model()
            val model = config?.let { PokerModel.of(context, it) }
            open(context).use { screen ->
                mutable.update { it.copy(phase = PokerPhase.PLAYING, model = config?.model) }
                screen.onPicture = { picture -> mutable.update { it.copy(picture = picture) } }
                PokerPlayer(screen, { PokerStyle.BALANCED }, { score -> mutable.update { it.copy(score = score) } },
                    ask = { question -> model?.reply(question) }).play()
            }
        } catch (stopped: PokerStopped) {
            trouble = stopped
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            AndroidAgentLogger.warn("poker stopped: type=${failure.safeLogType()}")
            trouble = PokerStopped(PokerTrouble.NO_PICTURE)
        } finally {
            stopped(trouble?.trouble, trouble?.detail.orEmpty())
        }
    }

    private fun stopped(trouble: PokerTrouble?, detail: String = "") =
        mutable.update { it.copy(phase = PokerPhase.IDLE, trouble = trouble, detail = detail, picture = it.picture.takeIf { _ -> trouble != null }) }

    /** 整机都没有网（飞行模式且没连 Wi-Fi）。系统不支持只断一个应用时，用这个代替。 */
    fun phoneOffline(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null

    private const val ENGINE_WAIT_MS = 20_000L
}
