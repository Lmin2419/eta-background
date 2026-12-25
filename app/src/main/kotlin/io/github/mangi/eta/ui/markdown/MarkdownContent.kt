package io.github.mangi.eta.ui.markdown

import io.github.mangi.eta.ui.components.StrokeKind
import io.github.mangi.eta.ui.components.ActionGlyph
import io.github.mangi.eta.ui.components.LocalAnswerSources
import io.github.mangi.eta.ui.components.inlineContent
import io.github.mangi.eta.ui.components.markSources
import io.github.mangi.eta.ui.components.sourceRanges
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.AlignmentLine
import io.github.mangi.eta.ui.artifact.ArtifactViewer
import io.github.mangi.eta.ui.artifact.asCsvArtifact
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.foundation.layout.heightIn
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 绘制一份已解析的 [MarkdownDocument]。
 *
 * 每个块以源码偏移作为组合 key；未变化的块是同一个实例，组合期直接跳过。传入
 * [reveal] 时文本块接入逐字显现：排版仍然一次完成，帧间推进只让绘制失效。
 */
@Composable
internal fun MarkdownContent(
    document: MarkdownDocument,
    style: MarkdownStyle,
    modifier: Modifier = Modifier,
    reveal: SmoothTextRevealCoordinator? = null,
) {
    val scope = remember(style, reveal) { MarkdownRenderScope(style, reveal) }
    MarkdownBlockColumn(blocks = document.blocks, scope = scope, compact = false, modifier = modifier)
}

/**
 * 独立滚动视口里的长篇静态 Markdown（上游 3.4.1 c6e46ff，记忆页 MEMORY.md 预览）：顶层块各占一个
 * LazyColumn 条目，几十 KiB 的文档首帧只组合、测量视口里的几个块，进入页面不卡。
 * （上游还把顶层列表拆成逐项条目；我们的列表组件不同，整块作为一项。）
 */
@Composable
internal fun LazyMarkdownContent(
    document: MarkdownDocument,
    style: MarkdownStyle,
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
) {
    val scope = remember(style) { MarkdownRenderScope(style, reveal = null) }
    val density = LocalDensity.current
    androidx.compose.foundation.lazy.LazyColumn(modifier = modifier, contentPadding = contentPadding) {
        document.blocks.forEachIndexed { index, block ->
            val gap = density.readingGap(document.blocks.getOrNull(index - 1), block, style.tone)
            item(key = block.offset) {
                if (gap > 0.dp) Spacer(Modifier.height(gap))
                MarkdownBlockView(block, scope)
            }
        }
    }
}

@Immutable
private class MarkdownRenderScope(
    val style: MarkdownStyle,
    val reveal: SmoothTextRevealCoordinator?,
    val inQuote: Boolean = false,
) {
    fun muted() = MarkdownRenderScope(style.muted(), reveal, inQuote = true)
}

/** 嵌套列表的层级只影响 marker 字形，用 CompositionLocal 传递，块组件不必逐层转发。 */
private val unstyled = AnnotatedString("")

// Includes every annotation type, including links, pronunciation and inline placeholders.
internal fun AnnotatedString.hasPlainLayout() = hasEqualAnnotations(unstyled)

private val LocalListDepth = compositionLocalOf { 0 }

@Composable
private fun MarkdownBlockColumn(
    blocks: List<MarkdownBlock>,
    scope: MarkdownRenderScope,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            key(block.offset) {
                val previous = blocks.getOrNull(index - 1)
                val gap = if (compact) {
                    with(density) { markdownCompactGap(previous, scope.style.tone).toDp() }
                } else {
                    density.readingGap(previous, block, scope.style.tone)
                }
                if (gap > 0.dp) Spacer(Modifier.height(gap))
                MarkdownBlockView(block, scope)
            }
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock, scope: MarkdownRenderScope) {
    when (block) {
        is MarkdownParagraph -> MarkdownText(block, scope.style.body, scope)
        is MarkdownHeading -> MarkdownText(
            block = block,
            style = scope.style.heading(block.level),
            scope = scope,
            modifier = Modifier.semantics { heading() },
        )
        is MarkdownCode -> MarkdownCodeBlock(block, scope)
        is MarkdownMath -> MarkdownDisplayMathBlock(
            block = block,
            style = scope.style,
            inQuote = scope.inQuote,
            reveal = scope.reveal,
        )
        is MarkdownQuote -> MarkdownQuoteBlock(block, scope)
        is MarkdownAlert -> MarkdownAlertBlock(block, scope)
        is MarkdownList -> MarkdownListBlock(block, scope)
        is MarkdownTable -> {
            MarkdownTableBlock(block, scope)
            // 与 CSV 围栏的门槛一致，首行表头加八行数据。全屏仍使用同一份表格布局。
            if (scope.reveal == null && scope.style.tone == MarkdownTone.Answer && block.rows.size >= 8) {
                val item = remember(block) { block.asCsvArtifact() }
                ArtifactViewer(item) { MarkdownTableBlock(block, scope) }
            }
        }
        is MarkdownTableCell -> MarkdownText(
            block = block,
            style = scope.style.table,
            scope = scope,
            maxInlineMathWidth = TableMaxColumnWidth - TableCellPadding * 2,
        )
        is MarkdownRule -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(0.5.dp)
                .background(scope.style.dividerColor),
        )
    }
}

@Composable
private fun MarkdownText(
    block: MarkdownTextBlock,
    style: TextStyle,
    scope: MarkdownRenderScope,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    maxInlineMathWidth: Dp? = null,
) {
    val sources = LocalAnswerSources.current
    val ranges = if (sources.isEmpty() || block !is MarkdownParagraph || scope.style.tone != MarkdownTone.Answer) {
        emptyList()
    } else remember(block, sources) {
        block.text.sourceRanges(sources).filter { range ->
            block.inlineMath.none { it.rangeStart < range.end && it.rangeEnd > range.start }
        }
    }
    val text = if (ranges.isEmpty()) block.text else remember(block, ranges) { block.text.markSources(ranges) }
    val math = if (block.inlineMath.isEmpty()) {
        emptyMap()
    } else {
        rememberInlineMathContentMap(
            text = block.text,
            specs = block.inlineMath,
            textStyle = style,
            fallbackColor = scope.style.textColor,
            maxInlineWidthDp = maxInlineMathWidth,
        )
    }
    val inlineContent = if (ranges.isEmpty()) math else remember(ranges, math, sources) {
        math + ranges.associate { it.key to it.inlineContent(sources[it.index]) }
    }
    val reveal = scope.reveal
    // 空单元格没有可显现的文字，也不占用显现协调器的 key。
    if (reveal == null || block.text.isEmpty()) {
        if (inlineContent.isEmpty() && text.hasPlainLayout()) {
            Text(text = text.text, style = style, softWrap = softWrap, modifier = modifier)
            return
        }
        Text(
            text = text,
            style = style,
            softWrap = softWrap,
            inlineContent = inlineContent,
            modifier = modifier,
        )
        return
    }
    val revealState = rememberSmoothTextRevealState(block.revealKey, reveal)
    val atomicSpans = if (block.inlineMath.isEmpty() && ranges.isEmpty()) {
        emptyList()
    } else {
        remember(block.inlineMath, ranges) {
            (block.inlineMath.map { RevealAtomicSpan(it.rangeStart, it.rangeEnd) } +
                ranges.map { RevealAtomicSpan(it.start, it.end) }).sortedBy { it.start }
        }
    }
    // 显现裁剪按字素边界逐帧变化，关闭像素对齐可避免裁剪边缘抖动。
    val animatedStyle = remember(style) { style.copy(textMotion = TextMotion.Animated) }
    Text(
        text = text,
        style = animatedStyle,
        softWrap = softWrap,
        inlineContent = inlineContent,
        modifier = modifier.smoothTextReveal(revealState),
        onTextLayout = { layout -> revealState.onTextLayout(block.text.text, layout, atomicSpans) },
    )
}

// ── 代码块 ──────────────────────────────────────────────────────────────

@Composable
private fun MarkdownCodeBlock(block: MarkdownCode, scope: MarkdownRenderScope) {
    io.github.mangi.eta.ui.artifact.ArtifactCard(block.language, block.text.text, scope.reveal != null) {
        MarkdownSourceBlock(if (it == block.text.text) block else block.copy(text = androidx.compose.ui.text.AnnotatedString(it)), scope)
    }
}

@Composable
private fun MarkdownSourceBlock(block: MarkdownCode, scope: MarkdownRenderScope) {
    val style = scope.style
    val shape = EtaShapes.radiusMd
    val raw = block.text.text
    val cut = remember(raw) { codePreviewEnd(raw) }
    var expanded by rememberSaveable(block.offset) { mutableStateOf(false) }
    val palette = EtaTheme.colors
    val motion = EtaTheme.motion
    val painted = remember(block, expanded, palette) {
        val preview = if (expanded || cut == raw.length) raw else raw.substring(0, cut)
        block.copy(text = codeInk(preview, block.language, palette))
    }
    val floor = with(LocalDensity.current) { style.code.lineHeight.toDp() * 2 }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(style.codeBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.language?.lowercase() ?: stringResource(R.string.markdown_code_block),
                style = EtaTheme.type.mono.copy(fontSize = EtaTypography.caption.fontSize),
                color = style.secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // 已解析的代码可能仍排在前一段之后，等这一块开始显现再开放复制。
            val reveal = scope.reveal
            val codeKey = block.revealKey
            val started by remember(reveal, codeKey) {
                derivedStateOf { reveal == null || codeKey in reveal.started.value }
            }
            CopyButton(text = raw.takeIf { it.isNotBlank() && started }, tint = style.secondaryColor)
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(style.dividerColor))
        val scroll = rememberScrollState()
        // 代码不折行，长行横向滚动，保留缩进与对齐。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (cut < raw.length && !motion.reduceMotion) Modifier.animateContentSize(motion.calm()) else Modifier)
                .readingEdge(scroll, style.codeBackground)
                .horizontalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .heightIn(min = floor),
        ) {
            MarkdownText(painted, style.code, scope, softWrap = false)
        }
        if (cut < raw.length) {
            Text(
                text = stringResource(if (expanded) R.string.speech_collapse else R.string.speech_expand),
                color = style.textColor,
                style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .heightIn(min = 44.dp).padding(vertical = 12.dp),
            )
        }
    }
}

/** 复制：图标 + 「复制」，点后变成对勾 +「已复制」1.4 秒，带缩放淡入。 */
@Composable
private fun CopyButton(text: String?, tint: Color) {
    val uiMotion = EtaTheme.motion
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptics = io.github.mangi.eta.ui.components.rememberEtaHaptics()
    var copied by remember(text != null) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400)
            copied = false
        }
    }
    val color = if (copied) EtaTheme.colors.accent else tint
    // 空壳仍测量本地化按钮的原宽高，不挂点击动作，也不向读屏暴露标签。
    val action = if (text == null) {
        Modifier.clearAndSetSemantics { hideFromAccessibility() }.graphicsLayer { alpha = 0f }
    } else {
        Modifier.clickable {
            @Suppress("DEPRECATION")
            clipboard.setText(AnnotatedString(text))
            if (!copied) haptics.confirm()
            copied = true
        }
    }
    Row(
        modifier = Modifier
            .clip(EtaShapes.radiusXs)
            .then(action)
            .heightIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionGlyph(StrokeKind.Copy, copied, color, Modifier.size(14.dp))
        io.github.mangi.eta.ui.components.EtaAnimatedContent(
            targetState = copied,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(uiMotion.short)) +
                    androidx.compose.animation.scaleIn(uiMotion.pop(), initialScale = 0.6f))
                    .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(uiMotion.micro)))
            },
            label = "codeCopy",
        ) { done ->
                Text(
                    text = stringResource(if (done) R.string.copy_copied else R.string.ui_copy_4edd1d),
                    style = EtaTheme.type.caption,
                    color = color,
                    modifier = Modifier.padding(start = 4.dp),
                )
        }
    }
}

// ── 引用与提示 ──────────────────────────────────────────────────────────

@Composable
private fun MarkdownQuoteBlock(block: MarkdownQuote, scope: MarkdownRenderScope) {
    val barColor = scope.style.dividerColor
    val mutedScope = remember(scope) { scope.muted() }
    MarkdownBlockColumn(
        blocks = block.blocks,
        scope = mutedScope,
        compact = false,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val width = 2.dp.toPx()
                drawLine(
                    color = barColor,
                    start = Offset(width / 2, width / 2),
                    end = Offset(width / 2, size.height - width / 2),
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                )
            }
            .padding(start = 16.dp),
    )
}

@Composable
private fun MarkdownAlertBlock(block: MarkdownAlert, scope: MarkdownRenderScope) {
    val accent = block.kind.accentColor()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = accent.copy(alpha = 0.08f), cornerRadius = 12.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = block.kind.icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = accent,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(block.kind.label),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
            )
        }
        if (block.blocks.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            MarkdownBlockColumn(blocks = block.blocks, scope = scope, compact = false)
        }
    }
}

private val MarkdownAlertKind.icon: ImageVector
    get() = when (this) {
        MarkdownAlertKind.Note -> EtaSymbols.Info
        MarkdownAlertKind.Tip -> EtaSymbols.Lightbulb
        MarkdownAlertKind.Important -> EtaSymbols.Feedback
        MarkdownAlertKind.Warning -> EtaSymbols.Warning
        MarkdownAlertKind.Caution -> EtaSymbols.Report
    }

private val MarkdownAlertKind.label: Int
    get() = when (this) {
        MarkdownAlertKind.Note -> R.string.markdown_alert_note
        MarkdownAlertKind.Tip -> R.string.markdown_alert_tip
        MarkdownAlertKind.Important -> R.string.markdown_alert_important
        MarkdownAlertKind.Warning -> R.string.markdown_alert_warning
        MarkdownAlertKind.Caution -> R.string.markdown_alert_caution
    }

@Composable
private fun MarkdownAlertKind.accentColor(): Color = when (this) {
    MarkdownAlertKind.Note -> MiuixTheme.colorScheme.primary
    MarkdownAlertKind.Tip -> StatusSuccess
    MarkdownAlertKind.Important -> AlertImportantColor
    MarkdownAlertKind.Warning -> StatusWarning
    MarkdownAlertKind.Caution -> MiuixTheme.colorScheme.error
}

private val AlertImportantColor: Color
    @Composable get() = EtaTheme.colors.attentionText

// ── 列表 ────────────────────────────────────────────────────────────────

@Composable
private fun MarkdownListBlock(block: MarkdownList, scope: MarkdownRenderScope) {
    val depth = LocalListDepth.current
    val answer = scope.style.tone == MarkdownTone.Answer
    val itemGap = when {
        answer -> 6.dp
        block.loose -> 8.dp
        else -> 2.dp
    }
    // 序号按本列表最长的数字预留宽度，各项正文左边缘对齐。
    val markerWidth = if (block.ordered) {
        val digits = (block.items.lastOrNull()?.number ?: 1).toString().length
        with(LocalDensity.current) { scope.style.body.fontSize.toDp() * (.62f * digits) + 8.dp }
    } else {
        14.dp
    }
    Column(Modifier.fillMaxWidth()) {
        block.items.forEachIndexed { index, item ->
            key(item.offset) {
                if (index > 0) Spacer(Modifier.height(itemGap))
                Row(Modifier.fillMaxWidth()) {
                    ListMarker(item = item, ordered = block.ordered, depth = depth, width = markerWidth, scope = scope)
                    CompositionLocalProvider(LocalListDepth provides depth + 1) {
                        MarkdownBlockColumn(
                            blocks = item.blocks,
                            scope = scope,
                            compact = !block.loose,
                            modifier = Modifier
                                .weight(1f)
                                .alignByBaseline(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.ListMarker(
    item: MarkdownListItem,
    ordered: Boolean,
    depth: Int,
    width: Dp,
    scope: MarkdownRenderScope,
) {
    val style = scope.style
    val reveal = scope.reveal
    // 在 graphicsLayer 内读取显现进度：块开始显现只让 marker 图层更新，不触发重组。
    val visibility = Modifier.graphicsLayer {
        alpha = if (listMarkerVisible(reveal != null, item.markerRevealKey, reveal?.started?.value)) 1f else 0f
    }
    val markerModifier = visibility
        .padding(end = 8.dp)
        .widthIn(min = width)
    when {
        item.checked != null -> {
            val lineHeight = with(LocalDensity.current) { style.body.lineHeight.toDp() }
            Box(markerModifier.height(lineHeight), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (item.checked) EtaSymbols.CheckBox else EtaSymbols.CheckBoxOutlineBlank,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (item.checked) MiuixTheme.colorScheme.primary else style.markerColor,
                )
            }
        }
        ordered -> Text(
            text = "${item.number}.",
            style = style.body,
            color = style.markerColor,
            textAlign = TextAlign.End,
            modifier = markerModifier.alignByBaseline(),
        )
        else -> Text(
            text = BULLETS[depth % BULLETS.size],
            style = style.body,
            color = style.markerColor,
            textAlign = TextAlign.Center,
            modifier = markerModifier.alignByBaseline(),
        )
    }
}

/**
 * 流式正文里 marker 与该项第一段文字同时出现；没有文字的空项在显现期间保持隐藏，
 * 避免先冒出孤立的圆点。
 */
internal fun listMarkerVisible(
    revealActive: Boolean,
    markerKey: RevealBlockKey?,
    started: Set<RevealBlockKey>?,
): Boolean = !revealActive || (markerKey != null && started?.contains(markerKey) == true)

private val BULLETS = listOf("•", "◦", "▪")

// ── 表格 ────────────────────────────────────────────────────────────────

/**
 * 列宽按内容自适应：每列取最宽单元格的自然宽度并限制在合理区间；总宽不足时按比例
 * 撑满可用宽度，超出时整体横向滚动。网格线与表头底色在绘制阶段按测量结果画出。
 */
@Composable
private fun MarkdownTableBlock(block: MarkdownTable, scope: MarkdownRenderScope) {
    val style = scope.style
    val bodyStyles = remember(style, block.alignments) {
        block.alignments.map { align -> style.table.copy(textAlign = align.textAlign) }
    }
    val end = remember(style) { style.table.copy(textAlign = TextAlign.End) }
    val headerStyles = remember(bodyStyles, block.rows) {
        bodyStyles.mapIndexed { column, body ->
            val numeric = block.rows.isNotEmpty() && block.rows.all { numericCell(it[column].text.text) }
            (if (numeric) end else body).copy(fontWeight = FontWeight.SemiBold)
        }
    }
    var grid by remember { mutableStateOf(TableGrid.Empty) }
    val lineColor = style.dividerColor
    val headerColor = style.tableHeaderBackground
    val columns = block.header.size
    if (columns == 0) return
    val background = EtaTheme.colors.canvas
    val fixedEdge = EtaTheme.colors.outlineStrong
    val scroll = rememberScrollState()
    val rows = remember(block) { listOf(block.header) + block.rows }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = constraints.maxWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(EtaShapes.radiusMd)
                .readingEdge(scroll, fixedEdge, tablePadding = TableCellPadding)
                .horizontalScroll(scroll),
        ) {
            Layout(
                modifier = Modifier
                    .drawBehind {
                        val current = grid
                        val headerHeight = current.rowHeights.firstOrNull() ?: return@drawBehind
                        drawRect(headerColor, size = Size(size.width, headerHeight.toFloat()))
                        val stroke = 0.5.dp.roundToPx().coerceAtLeast(1).toFloat()
                        var y = 0f
                        current.rowHeights.dropLast(1).forEach { height ->
                            y += height
                            drawRect(lineColor, Offset(0f, y - stroke), Size(size.width, stroke))
                        }
                    },
                content = {
                    rows.forEachIndexed { rowIndex, row ->
                        row.forEachIndexed { column, cell ->
                            val cellStyle = when {
                                rowIndex == 0 -> headerStyles[column]
                                numericCell(cell.text.text) -> end
                                else -> bodyStyles[column]
                            }
                            // Paint all the way to the bottom of a tall row, including any
                            // space below a short label. Scrolling cells run behind this layer.
                            val label = if (column != 0) Modifier else Modifier.drawBehind {
                                val height = grid.rowHeights.getOrNull(rowIndex)?.toFloat() ?: size.height
                                val top = -(grid.firstOffsets.getOrNull(rowIndex) ?: 0).toFloat()
                                drawRect(if (rowIndex == 0) headerColor else background,
                                    topLeft = Offset(0f, top), size = Size(size.width, height))
                                if (rowIndex < rows.lastIndex) {
                                    val stroke = .5.dp.roundToPx().coerceAtLeast(1).toFloat()
                                    drawRect(lineColor, Offset(0f, top + height - stroke), Size(size.width, stroke))
                                }
                                if (scroll.canScrollBackward) {
                                    val edge = 1.dp.roundToPx().coerceAtLeast(1).toFloat()
                                    drawRect(fixedEdge, Offset(size.width - edge, top), Size(edge, height))
                                }
                            }
                            MarkdownText(
                                block = cell,
                                style = cellStyle,
                                scope = scope,
                                // 单元格以固定宽度测量，不需要 fill；fill 会干扰列宽的固有尺寸查询。
                                modifier = label.padding(horizontal = TableCellPadding, vertical = 8.dp),
                                maxInlineMathWidth = TableMaxColumnWidth - TableCellPadding * 2,
                            )
                        }
                    }
                },
            ) { measurables, _ ->
                val rowCount = measurables.size / columns
                val minWidth = TableMinColumnWidth.roundToPx()
                val maxWidth = TableMaxColumnWidth.roundToPx()
                val natural = IntArray(columns) { column ->
                    (0 until rowCount).maxOf { row ->
                        measurables[row * columns + column].maxIntrinsicWidth(Constraints.Infinity)
                    }
                }
                val widths = tableColumnWidths(natural, availableWidth, minWidth, maxWidth)
                val placeables = measurables.mapIndexed { index, measurable ->
                    measurable.measure(Constraints.fixedWidth(widths[index % columns]))
                }
                val baselines = IntArray(placeables.size) { placeables[it][FirstBaseline] }
                val offsets = IntArray(placeables.size)
                val heights = IntArray(rowCount) { row ->
                    val cells = row * columns until (row + 1) * columns
                    val baseline = cells.maxOf { baselines[it] }
                    cells.maxOf { i ->
                        if (baselines[i] != AlignmentLine.Unspecified) offsets[i] = baseline - baselines[i]
                        placeables[i].height + offsets[i]
                    }
                }
                val next = TableGrid(widths.toList(), heights.toList(), List(rowCount) { offsets[it * columns] })
                if (next != grid) grid = next
                layout(widths.sum(), heights.sum()) {
                    var y = 0
                    for (row in 0 until rowCount) {
                        var x = 0
                        for (column in 0 until columns) {
                            val index = row * columns + column
                            val cell = placeables[index]
                            val top = y + offsets[index]
                            if (column == 0) cell.placeRelative(scroll.value, top, zIndex = 1f)
                            else cell.placeRelative(x, top)
                            x += widths[column]
                        }
                        y += heights[row]
                    }
                }
            }
        }
    }
}

/** 测量结果供绘制阶段画网格；只在绘制中读取，写入不会引起重组。 */
@Immutable
private data class TableGrid(val columnWidths: List<Int>, val rowHeights: List<Int>, val firstOffsets: List<Int> = emptyList()) {
    companion object {
        val Empty = TableGrid(emptyList(), emptyList())
    }
}

private val MarkdownColumnAlign.textAlign: TextAlign
    get() = when (this) {
        MarkdownColumnAlign.Start -> TextAlign.Start
        MarkdownColumnAlign.Center -> TextAlign.Center
        MarkdownColumnAlign.End -> TextAlign.End
    }

private val TableCellPadding = 12.dp
private val TableMinColumnWidth = 72.dp
private val TableMaxColumnWidth = 260.dp

/** 代码沿用 24dp。表格只淡出半个边距，最后几像素横滑时避开已经露全的右对齐数字。 */
private fun Modifier.readingEdge(scroll: ScrollState, background: Color, tablePadding: Dp? = null) = drawWithContent {
    drawContent()
    if (scroll.canScrollForward) {
        val width = if (tablePadding == null) 24.dp.toPx() else {
            val padding = tablePadding.roundToPx()
            val remaining = scroll.maxValue - scroll.value
            val gap = kotlin.math.abs(remaining - padding)
            minOf(padding / 2f, gap.coerceAtLeast(1).toFloat())
        }
        val left = (size.width - width).coerceAtLeast(0f)
        drawRect(
            brush = Brush.horizontalGradient(listOf(background.copy(alpha = 0f), background), left, size.width),
            topLeft = Offset(left, 0f),
            size = Size(size.width - left, size.height),
        )
    }
}
