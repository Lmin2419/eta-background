package io.github.mangi.eta.ui.theme

import io.github.mangi.eta.data.model.AppearanceThemePreset
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** 流光四色，从浅到深（屏幕边光、电源键助手边光、运行中圆环共用）。 */
@Immutable
data class GlowStops(val light: Color, val mid: Color, val main: Color, val deep: Color) {
    val all: List<Color> get() = listOf(light, mid, main, deep)
}

/** 2026111657：流光配色。默认跟随主题色；也可以单独选一组。 */
internal object EtaGlowPalettes {
    /** 经典珊瑚：焦糖主题和以前版本的流光。 */
    val CORAL = GlowStops(Color(0xFFF2B8A2), Color(0xFFE38D6F), Color(0xFFD97757), Color(0xFFB85A3A))
    /** 极光：蜂蜜 → 桃 → 玫瑰 → 薰衣草。 */
    val AURORA = GlowStops(Color(0xFFF6C177), Color(0xFFF2998A), Color(0xFFE2739F), Color(0xFF9B7BEA))
    val OCEAN = GlowStops(Color(0xFFA5E8F3), Color(0xFF5CC6E6), Color(0xFF3D8FE0), Color(0xFF4F5BD5))
    val FOREST = GlowStops(Color(0xFFCDEB9C), Color(0xFF8CD28B), Color(0xFF4BB37B), Color(0xFF2C8A6A))

    // 珊瑚那组的饱和度、亮度（HSL），换色相时照着它来，深浅层次和原来一样。
    private val TONES = arrayOf(0.755f to 0.79f, 0.674f to 0.66f, 0.631f to 0.60f, 0.52f to 0.47f)

    /** 用一个颜色的色相生成四档深浅；接近灰色的颜色保持灰调（饱和度不往上拉）。 */
    fun fromSeed(seed: Color): GlowStops {
        val hsl = EtaHsl.of(seed)
        val hue = hsl[0]
        val greyish = hsl[1] < 0.2f
        val tones = TONES.map { (sat, light) ->
            EtaHsl.color(hue, if (greyish) hsl[1] else sat, light)
        }
        return GlowStops(tones[0], tones[1], tones[2], tones[3])
    }

    fun preset(palette: AppearanceGlowPalette): GlowStops? = when (palette) {
        AppearanceGlowPalette.FOLLOW_THEME -> null
        AppearanceGlowPalette.CORAL -> CORAL
        AppearanceGlowPalette.AURORA -> AURORA
        AppearanceGlowPalette.OCEAN -> OCEAN
        AppearanceGlowPalette.FOREST -> FOREST
    }

    /** [systemAccent]：系统壁纸取色（「跟随壁纸」时用）；拿不到时流光回到珊瑚。 */
    fun resolve(appearance: AppearanceSettings, systemAccent: Color?): GlowStops {
        preset(appearance.glowPalette)?.let { return it }
        return when {
            !appearance.usesGeneratedAccent -> if (appearance.themePreset == AppearanceThemePreset.CLASSIC) CORAL
                else fromSeed(appearance.themePreset.colors(false).brand)
            appearance.accentColor == AppearanceAccentColor.SYSTEM -> systemAccent?.let(::fromSeed) ?: CORAL
            else -> fromSeed(appearance.accentSeedColor())
        }
    }
}

/**
 * 主进程里的浮窗共用保存的配色。任务预览等窗口可以设置自己的主题，不能覆盖其他窗口的流光。
 */
object EtaGlow {
    private val state = mutableStateOf(EtaGlowPalettes.CORAL)
    val stops: GlowStops get() = state.value

    fun set(stops: GlowStops) {
        if (state.value != stops) state.value = stops
    }

    internal suspend fun observe(appearance: Flow<AppearanceSettings>, systemAccent: Flow<Color?>) {
        combine(appearance, systemAccent, EtaGlowPalettes::resolve).collect(::set)
    }

    /** 壁纸取色的主色（Android 12 起）。 */
    fun systemAccent(context: Context): Color? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { Color(context.getColor(android.R.color.system_accent1_500)) }.getOrNull()
    } else null
}

/**
 * HSL 换算（色相 0–360、饱和度 0–1、亮度 0–1）。纯 Kotlin，不经过 android.graphics：
 * 主题色派生（提示条按钮字等）在本机 JVM 测试里也会算到。公式与 androidx ColorUtils 相同。
 */
internal object EtaHsl {
    fun of(color: Color): FloatArray {
        val r = color.red
        val g = color.green
        val b = color.blue
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        val d = max - min
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = (d / (1f - kotlin.math.abs(2f * l - 1f))).coerceIn(0f, 1f)
        val h = when (max) {
            r -> ((g - b) / d).mod(6f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return floatArrayOf(h.mod(360f), s, l)
    }

    fun color(h: Float, s: Float, l: Float): Color {
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val hp = h.mod(360f) / 60f
        val x = c * (1f - kotlin.math.abs(hp.mod(2f) - 1f))
        val (r, g, b) = when {
            hp < 1f -> Triple(c, x, 0f)
            hp < 2f -> Triple(x, c, 0f)
            hp < 3f -> Triple(0f, c, x)
            hp < 4f -> Triple(0f, x, c)
            hp < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = l - c / 2f
        fun channel(v: Float) = kotlin.math.round((v + m) * 255f).toInt().coerceIn(0, 255)
        return Color(channel(r), channel(g), channel(b))
    }
}
