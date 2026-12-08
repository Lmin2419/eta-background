package io.github.mangi.eta.ui.app.hub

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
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
 * 17.1「装上就能用」：五步引导（模型密钥 → 无障碍 → 悬浮窗 → Root 与后台屏 → 试跑示例任务）。
 * 新装（没看过引导、也没有可用模型）时自动打开一次；之后在「我」里随时回来。每一步都能跳过。
 */
internal object Onboarding {
    const val PREF_SEEN = "onboarding_seen"

    /** 本机测试（Robolectric）不自动弹引导，免得打乱其他页面的测试。 */
    val autoShowEnabled: Boolean get() = android.os.Build.FINGERPRINT != "robolectric"
    const val MODELS = "models"
    const val ACCESSIBILITY = "accessibility"
    const val OVERLAY = "overlay"
    const val ENGINE = "engine"
    const val TRY = "try"

    /** 有一个启用的服务商填了密钥（或登录了账号）就算「模型可用」。 */
    fun modelReady(providers: List<ProviderSetting>, signedIn: (ProviderSetting) -> Boolean): Boolean =
        providers.any { it.isEnabled && it.models.isNotEmpty() && (it.apiKey.isNotBlank() || signedIn(it)) }

    /** 只在第一次打开、而且还没有可用模型时自动弹出；老用户升级上来不打扰。 */
    fun shouldAutoShow(seen: Boolean, modelReady: Boolean): Boolean = !seen && !modelReady

    fun steps(modelReady: Boolean, permissions: PermissionHealthUiState, engineReady: Boolean?): List<OnboardingStep> {
        fun ok(id: String) = permissions.items.firstOrNull { it.id == id }?.status == PermissionStatusUi.Available
        return listOf(
            OnboardingStep(MODELS, R.string.onboarding_step_model_title, R.string.onboarding_step_model_summary,
                R.string.onboarding_action_setup, modelReady),
            OnboardingStep(ACCESSIBILITY, R.string.onboarding_step_accessibility_title, R.string.onboarding_step_accessibility_summary,
                R.string.onboarding_action_open, ok("accessibility")),
            OnboardingStep(OVERLAY, R.string.onboarding_step_overlay_title, R.string.onboarding_step_overlay_summary,
                R.string.onboarding_action_open, ok("overlay")),
            OnboardingStep(ENGINE, R.string.onboarding_step_engine_title, R.string.onboarding_step_engine_summary,
                R.string.onboarding_action_open, ok("root") && engineReady == true),
            OnboardingStep(TRY, R.string.onboarding_step_try_title, R.string.onboarding_step_try_summary,
                R.string.onboarding_action_try, false),
        )
    }
}

@Composable
internal fun OnboardingScreen(steps: List<OnboardingStep>, onStep: (String) -> Unit, onFinish: () -> Unit, onBack: () -> Unit) {
    MiuixScaffoldPage(title = stringResource(R.string.onboarding_title), onBack = onBack) {
        item(key = "intro") {
            Text(stringResource(R.string.onboarding_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
        }
        steps.forEachIndexed { index, step ->
            item(key = step.key) { StepCard(index + 1, step) { onStep(step.key) } }
        }
        item(key = "finish") {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp).clip(RoundedCornerShape(18.dp))
                    .background(EtaTheme.colors.accent).clickable(role = Role.Button, onClick = onFinish).padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.onboarding_finish), style = EtaTheme.type.rowTitle, color = Color.White)
            }
        }
    }
}

@Composable
private fun StepCard(number: Int, step: OnboardingStep, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp))
            .background(EtaTheme.colors.surfaceRaised).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(if (step.done) EtaTheme.colors.accent else EtaTheme.colors.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            if (step.done) Icon(Icons.Outlined.Check, stringResource(R.string.onboarding_done_step), Modifier.size(18.dp), tint = Color.White)
            else Text(number.toString(), fontSize = EtaTypography.subhead.fontSize, fontWeight = FontWeight.SemiBold, color = EtaTheme.colors.textPrimary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(step.title), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
            Text(stringResource(step.summary), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        }
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (step.done) EtaTheme.colors.surfaceSunken else EtaTheme.colors.textPrimary)
                .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(stringResource(if (step.done) R.string.onboarding_done_step else step.action), style = EtaTheme.type.subhead,
                color = if (step.done) EtaTheme.colors.textSecondary else EtaTheme.colors.surfaceRaised)
        }
    }
}
