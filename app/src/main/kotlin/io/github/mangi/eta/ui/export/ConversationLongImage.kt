package io.github.mangi.eta.ui.export

import android.text.SpannableStringBuilder
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.OutputStream
import java.io.IOException

/** Explicitly selected turns only. Never includes tool, thinking, model, timestamp or reference path
 * metadata. The caller supplies only user-selected data and must show preview before saving/sharing. */
internal object ConversationLongImage {
    enum class Speaker { USER, ASSISTANT }
    enum class LayoutStyle { ARTICLE, COMPACT, FOLIO }
    data class Block(val speaker: Speaker, val text: String, val omittedImages: Int = 0)
    data class Labels(val user: String, val assistant: String, val imagesOmitted: (Int) -> String)
    /** Values must come from the current theme (the renderer has no independent color palette). */
    data class Palette(val paper: Int, val ink: Int, val secondary: Int, val question: Int)
    data class Page(val number: Int, val width: Int, val height: Int)

    fun project(messages: List<AgentChatMessageUi>, selected: Set<String>): List<Block> =
        messages.asSequence().filter { it.id in selected }.mapNotNull {
            when (it) {
                is UserMessageUi -> {
                    val parsed = AgentFileReferencePromptCodec.parse(it.content)
                    // Malformed internal envelopes are returned verbatim by the shared codec.
                    // Do not export their potentially private metadata; a normal user's text
                    // that merely mentions the reserved phrase is not an envelope.
                    val reservedHeader = "# Files mentioned by the user:"
                    val hasReservedHeader = it.content == reservedHeader ||
                        it.content.startsWith("$reservedHeader\n") ||
                        it.content.startsWith("$reservedHeader\r")
                    if (hasReservedHeader && parsed.references.isEmpty()) null
                    else Block(Speaker.USER, parsed.request, it.images.size)
                }
                is AgentMessageUi -> if (it.isStreaming) null else Block(Speaker.ASSISTANT, it.content, it.images.size)
                else -> null
            }
        }.filter { it.text.isNotBlank() || it.omittedImages > 0 }.toList()

    const val MAX_PAGE_HEIGHT = 8192
    private const val MAX_INPUT_CHARS = 300_000
    private const val MAX_BLOCK_CHARS = 100_000
    private const val MAX_PAGES = 300

    private data class Slice(
        val layout: StaticLayout,
        val first: Int,
        val end: Int,
        val question: Boolean,
        val label: Boolean = false,
        val block: Int = -1,
        val x: Int,
    ) {
        val height: Int get() = layout.getLineBottom(end - 1) - layout.getLineTop(first)
    }

    /** Native-print adaptation of the repository's exact etax/design/brand/pang-glyph.svg.
     * Fixed local geometry only; the printed ink is supplied by the caller's theme.
     */
    private fun pawPair(): Path {
        val paw = PathParser().parsePathString(
            "M256,268 C306,268 350,302 367,344 C381,380 364,414 334,414 C316,414 306,406 290,406 " +
                "C276,406 268,414 256,414 C244,414 236,406 222,406 C206,406 196,414 178,414 " +
                "C148,414 131,380 145,344 C162,302 206,268 256,268 Z " +
                "M192.77,217.35 A37,45 -20 1,1 123.23,242.65 A37,45 -20 1,1 192.77,217.35 Z " +
                "M254.72,167.49 A37,45 -7 1,1 181.28,176.51 A37,45 -7 1,1 254.72,167.49 Z " +
                "M330.72,176.51 A37,45 7 1,1 257.28,167.49 A37,45 7 1,1 330.72,176.51 Z " +
                "M388.77,242.65 A37,45 20 1,1 319.23,217.35 A37,45 20 1,1 388.77,242.65 Z",
        ).toPath().asAndroidPath()
        return Path().apply {
            for ((x, y, scale) in listOf(Triple(190f, 318f, .64f), Triple(322f, 178f, .56f))) {
                val at = Matrix().apply {
                    setTranslate(-256f, -290f)
                    postScale(scale, scale)
                    postRotate(22f)
                    postTranslate(x, y)
                }
                addPath(paw, at)
            }
        }
    }

    /**
     * Renders selected text as a separate, line-wrapped printed layout, not a screenshot.
     * One bounded bitmap lives at a time. Oversized paragraphs are split at actual line boundaries,
     * never raster-cut mid-glyph. Image bodies remain intentionally unrendered until an authorized
     * local thumbnail resolver is provided; no URI is loaded or fetched here.
     */
    fun render(
        title: String,
        blocks: List<Block>,
        labels: Labels,
        palette: Palette,
        style: LayoutStyle,
        width: Int = 720,
        maxHeight: Int = MAX_PAGE_HEIGHT,
        watermark: Boolean = true,
        cancelled: () -> Boolean = { false },
        output: (Page) -> OutputStream,
    ): List<Page> {
        require(width in 240..1080 && maxHeight in 480..MAX_PAGE_HEIGHT)
        require(title.length <= 2048 && blocks.isNotEmpty())
        require(blocks.size <= 2000 && blocks.sumOf { it.text.length.toLong() } <= MAX_INPUT_CHARS)
        require(blocks.all { it.text.length <= MAX_BLOCK_CHARS && it.omittedImages >= 0 })
        val margin = when (style) {
            LayoutStyle.ARTICLE -> (width * .085f).toInt()
            LayoutStyle.COMPACT -> (width * .055f).toInt()
            LayoutStyle.FOLIO -> (width * .11f).toInt()
        }
        val gap = when (style) {
            LayoutStyle.ARTICLE -> (width * .035f).toInt()
            LayoutStyle.COMPACT -> (width * .022f).toInt()
            LayoutStyle.FOLIO -> (width * .045f).toInt()
        }
        val inner = width - margin * 2
        val bodySize = width * if (style == LayoutStyle.COMPACT) .039f else .041f
        val labelSize = width * .029f
        val cardInset = (width * .022f).toInt().coerceAtLeast(4)
        val cardWidth = if (style == LayoutStyle.COMPACT) (inner * .78f).toInt() else inner
        val answerIndent = if (style == LayoutStyle.FOLIO) (width * .065f).toInt() else 0
        fun makeLayout(
            text: CharSequence, size: Float, color: Int, bold: Boolean = false,
            column: Int = inner, alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        ): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, column)
                .setAlignment(alignment)
                .setIncludePad(false)
                .setLineSpacing(0f, if (style == LayoutStyle.COMPACT) 1.19f else 1.32f)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                .build()
        }
        val pages = mutableListOf<Page>()
        val slices = mutableListOf<Slice>()
        val footer = if (watermark) makeLayout("PANG", labelSize, palette.secondary,
            column = inner - labelSize.toInt() * 2) else null
        val brand = if (watermark) pawPair() else null
        val footerHeight = footer?.height?.plus(gap) ?: 0
        val capacity = maxHeight - margin * 2 - footerHeight
        require(capacity > bodySize * 2)
        var used = 0
        fun checkCancelled() { if (cancelled()) throw IOException("Export cancelled") }
        fun flush() {
            if (slices.isEmpty()) return
            checkCancelled()
            require(pages.size < MAX_PAGES) { "Too many image pages" }
            val height = (used + margin * 2 + footerHeight).coerceAtMost(maxHeight)
            val page = Page(pages.size + 1, width, height)
            val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.drawColor(palette.paper)
                var y = margin
                val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.question }
                val editorial = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.secondary
                    strokeWidth = (width * .0025f).coerceAtLeast(1f)
                }
                // A turn is one visual group on each page, even if its label and
                // body are measured separately. Continued pages get their own complete card.
                var index = 0
                while (index < slices.size) {
                    checkCancelled()
                    val head = slices[index]
                    var end = index + 1
                    while (end < slices.size && slices[end].block == head.block) end++
                    val bottom = y + (index until end).sumOf { i ->
                        val part = slices[i]
                        part.height + if (part.label) gap / 2 else gap
                    } - (if (slices[end - 1].label) gap / 2 else gap)
                    if (head.question) {
                        val radius = width * if (style == LayoutStyle.COMPACT) .026f else .018f
                        canvas.drawRoundRect(
                            (head.x - cardInset).toFloat(), (y - gap / 3).toFloat(),
                            (head.x + head.layout.width + cardInset).toFloat(), (bottom + gap / 3).toFloat(),
                            radius, radius, highlight,
                        )
                    } else if (style == LayoutStyle.FOLIO && head.block >= 0) {
                        val rule = (head.x - answerIndent / 2).toFloat()
                        canvas.drawLine(rule, y.toFloat(), rule, bottom.toFloat(), editorial)
                    }
                    for (i in index until end) {
                        checkCancelled()
                        val slice = slices[i]
                        canvas.withClip(slice.x, y, slice.x + slice.layout.width, y + slice.height) {
                            withTranslation(slice.x.toFloat(), (y - slice.layout.getLineTop(slice.first)).toFloat()) {
                                slice.layout.draw(this)
                            }
                        }
                        y += slice.height + if (slice.label) gap / 2 else gap
                    }
                    index = end
                }
                footer?.let {
                    val top = (height - margin - it.height).toFloat()
                    brand?.let { pair ->
                        // The canonical SVG viewBox is 92 76 325 344.
                        val size = it.height.toFloat()
                        val at = Matrix().apply {
                            setTranslate(-92f, -76f)
                            postScale(size / 344f, size / 344f)
                            postTranslate(margin.toFloat(), top)
                        }
                        val placed = Path().also { pair.transform(at, it) }
                        canvas.drawPath(placed, editorial)
                    }
                    canvas.withTranslation(margin + it.height + gap / 3f, top) { it.draw(this) }
                }
                output(page).use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG write failed") }
                pages.add(page)
            } finally {
                bitmap.recycle()
            }
            slices.clear(); used = 0
        }
        fun append(layout: StaticLayout, question: Boolean, label: Boolean = false, block: Int = -1, x: Int = margin) {
            var line = 0
            val spacing = if (label) gap / 2 else gap
            while (line < layout.lineCount) {
                checkCancelled()
                var end = line
                val top = layout.getLineTop(line)
                while (end < layout.lineCount &&
                    layout.getLineBottom(end) - top + spacing <= capacity - used) end++
                if (end == line) {
                    if (slices.isEmpty()) throw IOException("A displayed line does not fit the bounded page")
                    flush()
                    continue
                }
                val slice = Slice(layout, line, end, question, label, block, x)
                slices.add(slice)
                used += slice.height + spacing
                line = end
                if (line < layout.lineCount) flush()
            }
        }
        if (title.isNotBlank()) append(makeLayout(title, bodySize * 1.28f, palette.ink, bold = true,
            alignment = if (style == LayoutStyle.FOLIO) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL), false)
        for ((blockIndex, block) in blocks.withIndex()) {
            checkCancelled()
            val question = block.speaker == Speaker.USER
            val x = if (question) width - margin - cardWidth + cardInset else margin + answerIndent
            val column = if (question) cardWidth - cardInset * 2 else inner - answerIndent
            val label = makeLayout(if (question) labels.user else labels.assistant, labelSize, palette.secondary,
                bold = true, column = column)
            val text = SpannableStringBuilder().apply {
                // 用户说的话原样画；回答按 Markdown 排好再画。
                append(if (question) block.text else LongImageText((bodySize * 1.2f).toInt(), palette.secondary).styled(block.text))
                if (block.omittedImages != 0) {
                    if (isNotEmpty()) append("\n\n")
                    append(labels.imagesOmitted(block.omittedImages))
                }
            }
            val layout = makeLayout(text, bodySize, palette.ink, column = column)
            // Do not leave the speaker label alone at the foot of an image.
            if (used > 0 && label.height + gap / 2 + layout.getLineBottom(0) + gap > capacity - used) flush()
            append(label, question, label = true, block = blockIndex, x = x)
            append(layout, question, block = blockIndex, x = x)
        }
        flush()
        return pages.toList()
    }
}
