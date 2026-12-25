package io.github.mangi.eta.ui.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Immutable
data class EtaMotion(val reduceMotion: Boolean = false) {
    /** Navigation phases share the same curve. Followers wait only during entry. */
    enum class Beat { Lead, Follow, Finish }
    fun <T> beat(phase: Beat = Beat.Lead): androidx.compose.animation.core.FiniteAnimationSpec<T> {
        if (reduceMotion) return androidx.compose.animation.core.snap()
        return when (phase) {
            Beat.Lead -> androidx.compose.animation.core.tween(short, easing = standard)
            Beat.Follow -> androidx.compose.animation.core.tween(short, delayMillis = 50, easing = standard)
            Beat.Finish -> androidx.compose.animation.core.tween(micro, easing = standard)
        }
    }
    fun navigate(opening: Boolean): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.tween(if (opening) page else exitDuration(page), easing = pageEasing)
    fun returnGesture(): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = FollowStiffness, visibilityThreshold = .001f)

    /** 文字交接沿用短淡入。减少动效时取消等待，仍保留低干扰的淡化。 */
    fun <T> inkIn(): TweenSpec<T> = tween(short, easing = standard)
    fun <T> contentIn(): TweenSpec<T> = tween(medium, easing = emphasizedDecelerate)
    fun <T> contentOut(entry: Int = medium): TweenSpec<T> = tween(exitDuration(entry), easing = accelerate)
    val scrollPressDelay get() = 60L
    val taskInkDelay get() = if (reduceMotion) 0 else 60
    val dockInkDelay get() = if (reduceMotion) 0 else 45
    val browserScan get() = duration(680)
    fun browserTouch(held: Boolean) = duration(if (held) 580 else 420)
    fun browserTrail(millis: Int) = duration(millis.coerceIn(220, 900))

    val micro: Int get() = duration(100)
    val short: Int get() = duration(180)
    val medium: Int get() = duration(260)
    val long: Int get() = duration(380)
    val themeFade: Int get() = duration(240)
    fun homeGreetingExit(): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.tween(80, easing = standard)
    fun duration(millis: Int): Int = if (reduceMotion) 150 else millis
    fun exitDuration(enterMillis: Int): Int = duration((enterMillis * 0.7f).toInt())
    val standard get() = Standard
    val emphasizedDecelerate get() = EmphasizedDecelerate
    val accelerate get() = Accelerate
    /** 页面切换曲线：起步柔和、收尾很长，接近系统原生的整页推入手感（二级页、首页这一层共用）。 */
    val pageEasing get() = PageEasing
    val dampingRatio: Float get() = 0.86f
    val stiffness: Float get() = 420f
    /** 跟手：位置、尺寸。 */
    fun <T> follow(): androidx.compose.animation.core.FiniteAnimationSpec<T> =
        if (reduceMotion) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = FollowDamping, stiffness = FollowStiffness)
    /** 弹出：按钮、对勾、爪印这类小东西冒出来（30 号第 6 节 `pop`：0.6 / 800，回弹约 10%）。 */
    fun <T> pop(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(PopDamping, PopStiffness)

    // ---- 30 号第 6 节：平稳（大块的东西，不回弹） ----
    /** 菜单和弹出层长出、提示出现，约 240ms 到 90%、400ms 收尾。 */
    fun <T> calm(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(CalmDamping, CalmStiffness)
    /** 胶囊与岛共用临界阻尼，约 250 / 200ms 走完九成。 */
    fun <T> unfold(opening: Boolean = true): androidx.compose.animation.core.FiniteAnimationSpec<T> =
        springOrSnap(1f, if (opening) 240f else 380f)
    /** 桌面和手机浮窗要把末帧后的时间留给系统窗口重排。语音面板仍用原曲线。 */
    fun capsuleFold(opening: Boolean): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (opening) unfold() else springOrSnap(1f, CapsuleCloseStiffness)
    /** 底部面板、侧栏松手吸附，约 400ms。 */
    fun <T> settle(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(1f, SettleStiffness)
    /** 发送变形、面板和菜单互变，约 370ms，终点不到 1% 回弹。 */
    fun <T> morph(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(MorphDamping, MorphStiffness)

    /** 展开的卡片翻页时，下沿从旧的高度走到新的高度（像素，约 220ms 到九成，不回弹）。 */
    fun cardEdge(): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
        if (reduceMotion) androidx.compose.animation.core.snap()
        else androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = CardEdgeStiffness, visibilityThreshold = .5f)
    /** 旧的一页退到看不清了，新的一页才接上，字不叠在一起。 */
    val pageInkDelay get() = if (reduceMotion) 0 else 70

    // ---- 30 号第 6 节：弹性（小东西、跟手的东西） ----
    /** 底栏胶囊前沿：约 150ms 到位，回弹约 3%。 */
    fun <T> lively(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(LivelyDamping, LivelyStiffness)
    /** 灵动岛滴下一句话、滴成一张卡片：约 350ms 张开，几乎不回弹（2026122208，原来的回弹在真机上看着像跳了一下）。 */
    fun <T> drop(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(DropDamping, DropStiffness)
    /** 底栏胶囊后沿：比前沿晚 [livelyTrailLag] 才动，不回弹。 */
    fun <T> livelyTrail(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(1f, LivelyTrailStiffness)
    /** 后沿比前沿晚动的时间（毫秒）。 */
    val livelyTrailLag: Long get() = if (reduceMotion) 0L else 70L
    /** 按下缩到 [PressScale]。 */
    fun <T> pressDown(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(1f, PressDownStiffness)
    /** 松手弹回。 */
    fun <T> pressRelease(): androidx.compose.animation.core.FiniteAnimationSpec<T> = springOrSnap(PressReleaseDamping, PressReleaseStiffness)

    private fun <T> springOrSnap(damping: Float, stiffness: Float): androidx.compose.animation.core.FiniteAnimationSpec<T> =
        if (reduceMotion) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(damping, stiffness)
    /** 整页推入和返回。 */
    val page: Int get() = duration(350)
    val alertExit get() = duration(150)
    val toastEnter get() = duration(300)
    val toastExit get() = duration(200)
    val activityPulse = 820
    val breathing = 900
    val skeletonDelayMillis: Long get() = 300L
    val skeletonMinimumMillis: Long get() = 400L
    val sliderPressScale: Float get() = 1.12f
    val skeletonPulse = 600
    val imagePulse = 1200
    val shimmerPeriod = 1300
    val pawPeriod = 1400
    /** 运行中圆环：转一圈，和一伸一缩一次（2026122301）。两个周期不成倍数，看不出在重复。 */
    val ringRotationMillis: Int get() = 1_700
    val ringBreathMillis: Int get() = 2_600
    val auroraMillis: Int get() = 2_400

    /** Shared bounds to a page, about 370 ms in, 260 ms out. */
    fun sharedPage(open: Boolean) = springOrSnap<Float>(1f, if (open) MorphStiffness else PageReturn)
    val bodyDelayFraction get() = 60f / 370f
    val pageOpenMillis get() = if (reduceMotion) 0 else 370

    /** Task switch moves the incoming text and ring together without changing touch bounds. */
    val taskInkShiftDp get() = if (reduceMotion) 0 else 5
    fun taskInkAlpha(p: Float) = if (reduceMotion) 1f else 1f - .68f * kotlin.math.abs(p).coerceAtMost(1f)

    val attentionWashMillis get() = duration(200)
    val islandHoldMillis get() = 1200L
    fun islandContent(p: Float) = if (reduceMotion) p else ((p - .32f) / .58f).coerceIn(0f, 1f)

    fun panelScale(p: Float, opening: Boolean): Float =
        if (reduceMotion) 1f else 1f - (if (opening) .06f else .03f) * (1f - p.coerceIn(0f, 1f))
    /** 菜单、中框的底先盖实，再出字：半透明的时间越短，底下的字和菜单的字就越不会叠在一起（2026122401）。 */
    fun menuGrowth(p: Float) = if (reduceMotion) 1f else .64f + .36f * p.coerceIn(0f, 1f)

    fun panelAlpha(p: Float): Float = if (reduceMotion) p else (p / .3f).coerceIn(0f, 1f)
    fun panelInk(p: Float): Float = if (reduceMotion) 1f else ((p - .3f) / .45f).coerceIn(0f, 1f)

    /** 胶囊点开：说明那行先让到下面（[capsuleLineDown]），标题等它到位再出来（[capsuleInk]），
     * 下面的内容再等药丸拉到够宽（[capsuleBody]）。收起时倒着走。 */
    fun capsuleLineDown(p: Float): Float = (p / .5f).coerceIn(0f, 1f)
    fun capsuleInk(p: Float): Float = ((p - .55f) / .35f).coerceIn(0f, 1f)
    fun capsuleBody(p: Float): Float = ((p - .78f) / .2f).coerceIn(0f, 1f)

    val voiceColumnNanos get() = 70_000_000L
    val voiceAutoFraction get() = .5f
    // Keep the old and new lines on separate frames when the chat becomes ready.
    val voiceInkThreshold get() = .78f
    val voiceHandoffExit get() = if (reduceMotion) 0 else 80
    val voiceFirstLight get() = .12f

    companion object {
        const val PageReturn = 1000f
        const val SendSwitchMillis = 120
        val Default = EtaMotion()
        const val FollowDamping = 0.86f
        const val StreamPaceSeconds = .085f
        const val FirstWordFadeMillis = 80
        const val StreamSettleMillis = 120
        const val FollowStiffness = 420f
        const val PopDamping = 0.6f
        const val PopStiffness = 800f
        // 菜单和收藏、播放等单色图标共用。约 240ms 走完大部分路程。
        const val CalmDamping = 1f
        const val CalmStiffness = 550f
        const val CapsuleCloseStiffness = 550f
        const val CardEdgeStiffness = 320f
        const val SettleStiffness = 380f
        const val MorphDamping = 0.95f
        const val MorphStiffness = 500f
        const val LivelyDamping = 0.75f
        const val LivelyStiffness = 1000f
        const val LivelyTrailStiffness = 500f
        const val DropDamping = 0.92f
        const val DropStiffness = 260f
        const val PressDownStiffness = 1500f
        const val PressReleaseDamping = 0.55f
        const val PressReleaseStiffness = 700f
        /** 按下时缩到的比例。 */
        const val PressScale = 0.95f
        /** 面板、侧栏、长按菜单背后的压暗：20% 黑。 */
        const val ScrimAlpha = 0.20f
        private val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
        private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        private val Accelerate = CubicBezierEasing(0.3f, 0f, 1f, 1f)
        private val PageEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    }
}

/** Android's accessibility "remove animations" setting also writes this duration scale. */
@Composable
internal fun rememberEtaMotion(): EtaMotion {
    val resolver = LocalContext.current.contentResolver
    fun reduced() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reduceMotion by remember(resolver) { mutableStateOf(reduced()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduceMotion = reduced() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        reduceMotion = reduced()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return remember(reduceMotion) { EtaMotion(reduceMotion) }
}
