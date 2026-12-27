package io.github.mangi.eta.ui.screens.settings

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.theme.EtaArtworkColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.components.EtaPreferenceRow
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaGlowPalettes
import io.github.mangi.eta.ui.theme.EtaHsl
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.GlowStops
import io.github.mangi.eta.ui.theme.seedColor
import io.github.mangi.eta.ui.theme.colors
import io.github.mangi.eta.data.model.AppearanceThemePreset
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField

/**
 * 2026111657「配色」：焦糖（默认）、跟随壁纸、八个预设、自定义。以前主题色藏在「Monet 取色」开关下面，
 * 关着时选不到；现在一排色块直接点。存储沿用原来的字段：焦糖 = 不取色 + SYSTEM，跟随壁纸 = 取色 + SYSTEM。
 */
internal object ColorSchemeChoices {
    const val CARAMEL = "caramel"
    const val WALLPAPER = "wallpaper"
    const val CUSTOM = "custom"

    /** 色块顺序：焦糖、跟随壁纸、八个预设、自定义。 */
    val presets = listOf(
        AppearanceAccentColor.BLUE, AppearanceAccentColor.PURPLE, AppearanceAccentColor.PINK, AppearanceAccentColor.RED,
        AppearanceAccentColor.ORANGE, AppearanceAccentColor.YELLOW, AppearanceAccentColor.GREEN, AppearanceAccentColor.TEAL,
    )

    fun keys(wallpaperAvailable: Boolean): List<String> =
        listOf(CARAMEL) + (if (wallpaperAvailable) listOf(WALLPAPER) else emptyList()) +
            presets.map { it.persistedValue } + CUSTOM

    fun selectedKey(appearance: AppearanceSettings): String = when {
        appearance.accentColor == AppearanceAccentColor.CUSTOM -> CUSTOM
        appearance.accentColor != AppearanceAccentColor.SYSTEM -> appearance.accentColor.persistedValue
        appearance.monetEnabled -> WALLPAPER
        else -> CARAMEL
    }

    fun apply(appearance: AppearanceSettings, key: String, customArgb: Long? = null): AppearanceSettings = when (key) {
        CARAMEL -> appearance.copy(monetEnabled = false, accentColor = AppearanceAccentColor.SYSTEM)
        WALLPAPER -> appearance.copy(monetEnabled = true, accentColor = AppearanceAccentColor.SYSTEM)
        CUSTOM -> appearance.copy(monetEnabled = false, accentColor = AppearanceAccentColor.CUSTOM,
            customAccentArgb = customArgb ?: appearance.customAccentArgb)
        else -> appearance.copy(monetEnabled = false, accentColor = AppearanceAccentColor.fromPersistedValue(key))
    }

    fun labelRes(key: String): Int = when (key) {
        CARAMEL -> R.string.appearance_accent_caramel
        WALLPAPER -> R.string.appearance_accent_system
        CUSTOM -> R.string.appearance_accent_custom
        AppearanceAccentColor.BLUE.persistedValue -> R.string.appearance_accent_blue
        AppearanceAccentColor.PURPLE.persistedValue -> R.string.appearance_accent_purple
        AppearanceAccentColor.PINK.persistedValue -> R.string.appearance_accent_pink
        AppearanceAccentColor.RED.persistedValue -> R.string.appearance_accent_red
        AppearanceAccentColor.ORANGE.persistedValue -> R.string.appearance_accent_orange
        AppearanceAccentColor.YELLOW.persistedValue -> R.string.appearance_accent_yellow
        AppearanceAccentColor.GREEN.persistedValue -> R.string.appearance_accent_green
        else -> R.string.appearance_accent_teal
    }

    /** 「#3482FF」这样的写法；解析不了返回 null（只认 6 位）。 */
    fun parseHex(text: String): Long? {
        val raw = text.trim().removePrefix("#")
        if (raw.length != 6 || raw.any { it.digitToIntOrNull(16) == null }) return null
        return 0xFF000000L or raw.toLong(16)
    }

    fun hex(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)
}



/** 「配色」一行：标题、当前名字、一排色块。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentSchemeRow(appearance: AppearanceSettings, onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit) {
    val context = LocalContext.current
    val wallpaper = remember(context) { EtaGlow.systemAccent(context) }
    val selected = ColorSchemeChoices.selectedKey(appearance)
    var editing by remember { mutableStateOf(false) }
    val defaultAccent = appearance.themePreset.colors(EtaTheme.colors.isDark).brand
    fun label(key: String) = if (key == ColorSchemeChoices.CARAMEL && appearance.themePreset != AppearanceThemePreset.CLASSIC)
        R.string.appearance_preset_accent else ColorSchemeChoices.labelRes(key)
    val selectedName = stringResource(label(selected)).let { name ->
        if (selected == ColorSchemeChoices.CUSTOM) "$name · ${ColorSchemeChoices.hex(appearance.customAccentArgb)}" else name
    }
    EtaPreferenceRow(
        title = stringResource(R.string.appearance_accent_color),
        summary = selectedName,
        bottomAction = {
            Text(stringResource(R.string.appearance_accent_summary), style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(bottom = 10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ColorSchemeChoices.keys(wallpaper != null).forEach { key ->
                    val label = stringResource(label(key))
                    val fill: Brush = when (key) {
                        ColorSchemeChoices.CARAMEL -> Brush.linearGradient(listOf(defaultAccent, defaultAccent))
                        ColorSchemeChoices.WALLPAPER -> (wallpaper ?: EtaArtworkColors.CaramelSwatch).let { Brush.linearGradient(listOf(it, it)) }
                        ColorSchemeChoices.CUSTOM -> Brush.sweepGradient(EtaArtworkColors.HueSweep)
                        else -> AppearanceAccentColor.fromPersistedValue(key).seedColor().let { Brush.linearGradient(listOf(it, it)) }
                    }
                    val inner = if (key == ColorSchemeChoices.CUSTOM && selected == key) Color(appearance.customAccentArgb.toInt()) else null
                    Swatch(
                        label = label,
                        fill = fill,
                        innerColor = inner,
                        selected = selected == key,
                        badge = when (key) {
                            ColorSchemeChoices.WALLPAPER -> SwatchBadge.WALLPAPER
                            ColorSchemeChoices.CUSTOM -> SwatchBadge.EDIT
                            else -> SwatchBadge.NONE
                        },
                        onClick = {
                            if (key == ColorSchemeChoices.CUSTOM) editing = true
                            else onUpdate { ColorSchemeChoices.apply(it, key) }
                        },
                    )
                }
            }
        },
    )
    CustomColorDialog(
        show = editing,
        initialArgb = appearance.customAccentArgb,
        onDismiss = { editing = false },
        onConfirm = { argb ->
            editing = false
            onUpdate { ColorSchemeChoices.apply(it, ColorSchemeChoices.CUSTOM, argb) }
        },
    )
}

private enum class SwatchBadge { NONE, WALLPAPER, EDIT }

@Composable
private fun Swatch(label: String, fill: Brush, innerColor: Color?, selected: Boolean, badge: SwatchBadge, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    val description = if (selected) stringResource(R.string.appearance_accent_selected, label) else label
    // 大字号时色块格子跟着变宽（每行少放几个），名字不被截成「Car…」。
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    Column(
        modifier = Modifier.width(56.dp * fontScale).clip(EtaShapes.radiusMd)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description; this.selected = selected }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(44.dp).border(2.dp, colors.textPrimary, CircleShape))
            Box(Modifier.size(34.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                if (innerColor != null) Box(Modifier.size(24.dp).clip(CircleShape).background(innerColor))
                val glyphTint = if ((innerColor ?: Color.Black).luminance() > 0.55f) EtaArtworkColors.darkInk else Color.White
                when {
                    selected && badge != SwatchBadge.EDIT -> Icon(EtaSymbols.Check, null, Modifier.size(18.dp), tint = Color.White)
                    badge == SwatchBadge.WALLPAPER -> Icon(EtaSymbols.Wallpaper, null, Modifier.size(16.dp), tint = Color.White)
                    badge == SwatchBadge.EDIT -> Icon(EtaSymbols.Edit, null, Modifier.size(14.dp), tint = glyphTint)
                }
            }
        }
        Text(label, style = EtaTheme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            color = if (selected) colors.textPrimary else colors.textSecondary, modifier = Modifier.padding(top = 2.dp).clearAndSetSemantics {})
    }
}

/** 「流光配色」一行：跟随主题（默认）+ 四组预设，每组画成一段渐变。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlowPaletteRow(appearance: AppearanceSettings, onUpdate: ((AppearanceSettings) -> AppearanceSettings) -> Unit) {
    val context = LocalContext.current
    val labels = mapOf(
        AppearanceGlowPalette.FOLLOW_THEME to stringResource(R.string.appearance_glow_palette_follow),
        AppearanceGlowPalette.CORAL to stringResource(R.string.appearance_glow_palette_coral),
        AppearanceGlowPalette.AURORA to stringResource(R.string.appearance_glow_palette_aurora),
        AppearanceGlowPalette.OCEAN to stringResource(R.string.appearance_glow_palette_ocean),
        AppearanceGlowPalette.FOREST to stringResource(R.string.appearance_glow_palette_forest),
    )
    val systemAccent = remember(context) { EtaGlow.systemAccent(context) }
    EtaPreferenceRow(
        title = stringResource(R.string.appearance_glow_palette),
        summary = stringResource(R.string.appearance_glow_palette_summary),
        bottomAction = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppearanceGlowPalette.entries.forEach { palette ->
                    val stops = EtaGlowPalettes.resolve(appearance.copy(glowPalette = palette), systemAccent)
                    GlowChip(labels.getValue(palette), stops, appearance.glowPalette == palette) {
                        onUpdate { it.copy(glowPalette = palette) }
                    }
                }
            }
        },
    )
}

@Composable
private fun GlowChip(label: String, stops: GlowStops, selected: Boolean, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    val description = if (selected) stringResource(R.string.appearance_accent_selected, label) else label
    Column(
        modifier = Modifier.clip(EtaShapes.radiusMd)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description; this.selected = selected }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.width(56.dp).height(26.dp)
                .then(if (selected) Modifier.border(2.dp, colors.textPrimary, EtaShapes.radiusMd) else Modifier)
                .padding(4.dp).clip(EtaShapes.radiusSm)
                .background(Brush.horizontalGradient(stops.all)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(EtaSymbols.Check, null, Modifier.size(14.dp), tint = Color.White)
        }
        Text(label, style = EtaTheme.type.caption, maxLines = 1, color = if (selected) colors.textPrimary else colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {})
    }
}

/** 自定义颜色：色相、鲜艳、深浅三条可拖，也能直接填色值；下面一段是这个颜色生成的流光。 */
@Composable
private fun CustomColorDialog(show: Boolean, initialArgb: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    var hsl by remember(show, initialArgb) {
        mutableStateOf(EtaHsl.of(Color(initialArgb.toInt())).toList())
    }
    val argb = hslArgb(hsl)
    var hexText by remember(show, initialArgb) { mutableStateOf(ColorSchemeChoices.hex(initialArgb)) }
    fun setHsl(next: List<Float>) {
        hsl = next
        hexText = ColorSchemeChoices.hex(hslArgb(next))
    }
    EtaSheet(
        show = show,
        title = stringResource(R.string.appearance_custom_color_title),
        summary = stringResource(R.string.appearance_custom_color_summary),
        onDismissRequest = onDismiss, scrollContent = true
    ) {
        Column {
            val color = Color(argb.toInt())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f).height(10.dp).clip(EtaShapes.radiusFull)
                    .background(Brush.horizontalGradient(EtaGlowPalettes.fromSeed(color).all)))
            }
            val (h, s, l) = hsl
            ColorBar(stringResource(R.string.appearance_custom_hue), h / 360f,
                listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { hslColor(it, maxOf(s, 0.5f), 0.5f) }, color) {
                setHsl(listOf(it * 360f, s, l))
            }
            ColorBar(stringResource(R.string.appearance_custom_saturation), s,
                listOf(hslColor(h, 0f, l), hslColor(h, 1f, l)), color) { setHsl(listOf(h, it, l)) }
            // 深浅只给 0.15–0.85：太黑太白当主题色看不清。
            ColorBar(stringResource(R.string.appearance_custom_lightness), ((l - 0.15f) / 0.7f).coerceIn(0f, 1f),
                listOf(hslColor(h, s, 0.15f), hslColor(h, s, 0.5f), hslColor(h, s, 0.85f)), color) {
                setHsl(listOf(h, s, 0.15f + it * 0.7f))
            }
            EtaTextField(
                value = hexText,
                onValueChange = { value ->
                    hexText = value.take(7)
                    ColorSchemeChoices.parseHex(value)?.let { parsed ->
                        hsl = EtaHsl.of(Color(parsed.toInt())).toList()
                    }
                },
                label = stringResource(R.string.appearance_custom_hex),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_save),
                onCancel = onDismiss,
                onConfirm = { onConfirm(argb) },
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

private fun hslColor(h: Float, s: Float, l: Float) = EtaHsl.color(h.coerceIn(0f, 359.9f), s, l)

private fun hslArgb(hsl: List<Float>): Long = EtaHsl.color(hsl[0], hsl[1], hsl[2]).toArgb().toLong() and 0xFFFFFFFFL

/** 一条可拖的渐变条（0–1）；读屏可以直接设值。 */
@Composable
private fun ColorBar(label: String, value: Float, track: List<Color>, thumb: Color, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(onChange)
    Text(label, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(top = 12.dp))
    Box(
        Modifier.fillMaxWidth().height(32.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { latest(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { latest((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    latest((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .drawBehind {
                val barHeight = 12.dp.toPx()
                val top = (size.height - barHeight) / 2
                drawRoundRect(Brush.horizontalGradient(track), topLeft = Offset(0f, top),
                    size = Size(size.width, barHeight), cornerRadius = CornerRadius(barHeight / 2))
                val radius = 11.dp.toPx()
                val x = (value.coerceIn(0f, 1f) * size.width).coerceIn(radius, size.width - radius)
                val center = Offset(x, size.height / 2)
                drawCircle(Color.White, radius, center)
                drawCircle(thumb, radius - 3.dp.toPx(), center)
                drawCircle(Color.Black.copy(alpha = 0.18f), radius, center, style = Stroke(1.dp.toPx()))
            },
    )
}
