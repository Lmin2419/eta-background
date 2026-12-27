package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.provider.Settings
import io.github.mangi.eta.core.compat.defaultVibratorCompat

/**
 * Agent 前台操作的触感语义。
 *
 * 优先让系统根据线性马达能力渲染预定义 primitive；设备不支持时退回系统 effect，
 * 避免固定时长、默认振幅带来的持续嗡鸣感。
 */
internal object AgentHapticFeedback {
    enum class Type(
        val primitiveId: Int?,
        val primitiveScale: Float,
        val fallbackEffectId: Int,
    ) {
        TAP(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_CLICK,
            primitiveScale = 0.45f,
            fallbackEffectId = VibrationEffect.EFFECT_TICK,
        ),
        LONG_PRESS(
            primitiveId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else null,
            primitiveScale = 0.7f,
            fallbackEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
        ),
        SWIPE(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_TICK,
            primitiveScale = 0.32f,
            fallbackEffectId = VibrationEffect.EFFECT_TICK,
        ),
        RUN_STARTED(
            primitiveId = VibrationEffect.Composition.PRIMITIVE_CLICK,
            primitiveScale = 0.62f,
            fallbackEffectId = VibrationEffect.EFFECT_CLICK,
        ),
    }

    fun perform(context: Context, type: Type) {
        if (!isSystemHapticEnabled(context)) return
        val vibrator = context.defaultVibratorCompat() ?: return
        if (!vibrator.hasVibrator()) return

        runCatching {
            val primitive = type.primitiveId
            val effect = if (primitive != null && vibrator.arePrimitivesSupported(primitive).firstOrNull() == true) {
                VibrationEffect.startComposition()
                    .addPrimitive(primitive, type.primitiveScale)
                    .compose()
            } else {
                VibrationEffect.createPredefined(type.fallbackEffectId)
            }
            vibrator.vibrate(effect)
        }
    }

    @Suppress("DEPRECATION")
    private fun isSystemHapticEnabled(context: Context): Boolean =
        runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
}
