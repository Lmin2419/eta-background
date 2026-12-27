package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import io.github.mangi.eta.ui.components.PhoneSystemChoice
import io.github.mangi.eta.ui.components.PhoneSystemPicker
import android.os.Build
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind

import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 17.1 上手引导的一步：[done] 为真时显示对勾，按钮仍可再点（比如换模型）。 */
internal data class OnboardingStep(
    val key: String,
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    @param:StringRes val action: Int,
    val done: Boolean,
)

/**
 * 17.1「装上就能用」：四步引导（模型密钥 → 一键开权限 → Root 与后台屏 → 试跑示例任务）。
 * 新装（没看过引导、也没有可用模型）时自动打开一次；之后在「我」里随时回来。每一步都能跳过。
 */
internal object Onboarding {
    const val PREF_SEEN = "onboarding_seen"

    /** 本机测试（Robolectric）不自动弹引导，免得打乱其他页面的测试。 */
    val autoShowEnabled: Boolean get() = Build.FINGERPRINT != "robolectric"
    const val MODELS = "models"
    const val PERMISSIONS = "permissions"
    const val ENGINE = "engine"
    const val TRY = "try"

    /** 有一个启用的服务商填了密钥（或登录了账号）就算「模型可用」。 */
    fun modelReady(providers: List<ProviderSetting>, signedIn: (ProviderSetting) -> Boolean): Boolean =
        providers.any { it.isEnabled && it.models.isNotEmpty() && (it.apiKey.isNotBlank() || signedIn(it)) }

    /** 只在第一次打开、而且还没有可用模型时自动弹出；老用户升级上来不打扰。 */
    fun shouldAutoShow(seen: Boolean, modelReady: Boolean): Boolean = !seen && !modelReady

    @StringRes
    fun sampleTask(harmony: Boolean, rootAvailable: Boolean): Int = when {
        harmony -> R.string.onboarding_sample_task_harmony
        rootAvailable -> R.string.onboarding_sample_task_background
        else -> R.string.onboarding_sample_task
    }

    fun steps(modelReady: Boolean, permissions: PermissionHealthUiState, engineReady: Boolean?, harmony: Boolean = false): List<OnboardingStep> {
        fun ok(id: String) = permissions.items.firstOrNull { it.id == id }?.status == PermissionStatusUi.Available
        val model = OnboardingStep(MODELS, R.string.onboarding_step_model_title, R.string.onboarding_step_model_summary,
            R.string.onboarding_action_setup, modelReady)
        // 鸿蒙上没有安卓的无障碍、Root 和后台屏：只检查悬浮窗。
        if (harmony) return listOf(
            model,
            OnboardingStep(PERMISSIONS, R.string.eta_ready_overlay, R.string.onboarding_step_permissions_harmony_summary,
                R.string.onboarding_action_open, ok("overlay")),
            OnboardingStep(TRY, R.string.onboarding_step_try_harmony_title, R.string.onboarding_step_try_harmony_summary,
                R.string.onboarding_action_try, false),
        )
        return listOf(
            model,
            OnboardingStep(PERMISSIONS, R.string.onboarding_step_permissions_title,
                if (Build.VERSION.SDK_INT in Build.VERSION_CODES.R..Build.VERSION_CODES.S_V2)
                    R.string.device_onboarding_permissions_legacy else R.string.onboarding_step_permissions_summary,
                R.string.onboarding_action_open, ok("accessibility") && ok("overlay")),
            OnboardingStep(ENGINE, R.string.onboarding_step_engine_title, R.string.onboarding_step_engine_summary,
                R.string.onboarding_action_open, ok("root") && engineReady == true),
            OnboardingStep(TRY, R.string.onboarding_step_try_title, R.string.onboarding_step_try_summary,
                R.string.onboarding_action_try, false),
        )
    }
}

@Composable
internal fun OnboardingScreen(steps: List<OnboardingStep>, onStep: (String) -> Unit, onFinish: () -> Unit, onBack: () -> Unit,
    system: PhoneSystemChoice = io.github.mangi.eta.ui.components.rememberPhoneSystem()) {
    val largeType = LocalDensity.current.fontScale >= 1.5f && steps.any { it.key == Onboarding.PERMISSIONS }
    MiuixScaffoldPage(title = stringResource(R.string.onboarding_title), onBack = onBack) {
        item(key = "intro") {
            Text(stringResource(if (system.harmony) R.string.onboarding_intro_harmony else R.string.onboarding_intro),
                Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
        }
        // 大字号下先露出模型和权限步骤，系统选项仍紧挨权限入口。
        if (!largeType) item(key = "phone_system") { PhoneSystemPicker(system) }
        steps.forEachIndexed { index, step ->
            item(key = step.key) { StepCard(index + 1, step) { onStep(step.key) } }
            if (largeType && step.key == Onboarding.PERMISSIONS) {
                item(key = "phone_system") { PhoneSystemPicker(system) }
            }
        }
        item(key = "finish") {
            EtaButton(stringResource(R.string.onboarding_finish), onFinish,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                minHeight = 50.dp, cornerRadius = 25.dp, kind = EtaButtonKind.Primary,
                textStyle = EtaTheme.type.headline)
        }
    }
}

@Composable
private fun StepCard(number: Int, step: OnboardingStep, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(EtaShapes.radiusLg)
            .background(EtaTheme.colors.surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 字号调大时圆跟着变大，数字不会顶到边。
        val side = with(LocalDensity.current) { maxOf(30.dp, EtaTheme.type.subhead.lineHeight.toDp() + 6.dp) }
        Box(
            Modifier.size(side).clip(CircleShape)
                .background(if (step.done) EtaTheme.colors.success else EtaTheme.colors.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            if (step.done) Icon(EtaSymbols.Check, stringResource(R.string.onboarding_done_step), Modifier.size(side - 12.dp), tint = Color.White)
            else Text(number.toString(), fontSize = EtaTypography.subhead.fontSize, fontWeight = FontWeight.SemiBold, color = EtaTheme.colors.textPrimary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(step.title), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
            Text(stringResource(step.summary), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        // 一屏只有一个主按钮（底部「开始使用」，23 号第 19.3 节）：每一步用灰底主色字的次要按钮，做完了只留主色字。
        EtaButton(stringResource(if (step.done) R.string.onboarding_done_step else step.action), onClick,
            kind = if (step.done) EtaButtonKind.Ghost else EtaButtonKind.Tonal,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp))
    }
}
