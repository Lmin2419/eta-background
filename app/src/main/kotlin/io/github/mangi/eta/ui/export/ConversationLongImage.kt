package io.github.mangi.eta.ui.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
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

    private const val MAX_PAGE_HEIGHT = 4096
    private const val MAX_INPUT_CHARS = 300_000
    private const val MAX_BLOCK_CHARS = 100_000
    private const val MAX_PAGES = 300

    private data class Slice(
        val layout: StaticLayout,
        val first: Int,
        val end: Int,
        val question: Boolean,
        val label: Boolean = false,
    ) {
        val height: Int get() = layout.getLineBottom(end - 1) - layout.getLineTop(first)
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
        fun makeLayout(text: String, size: Float, color: Int, bold: Boolean = false): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, inner)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setLineSpacing(0f, if (style == LayoutStyle.COMPACT) 1.19f else 1.32f)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                .build()
        }
        val pages = mutableListOf<Page>()
        val slices = mutableListOf<Slice>()
        val footer = if (watermark) makeLayout("PANG", labelSize, palette.secondary) else null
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
                slices.forEach { slice ->
                    checkCancelled()
                    if (slice.question) {
                        canvas.drawRect((margin - gap / 3).toFloat(), y.toFloat(),
                            (width - margin + gap / 3).toFloat(), (y + slice.height).toFloat(), highlight)
                    }
                    canvas.withClip(margin, y, width - margin, y + slice.height) {
                        withTranslation(margin.toFloat(), (y - slice.layout.getLineTop(slice.first)).toFloat()) {
                            slice.layout.draw(this)
                        }
                    }
                    y += slice.height + if (slice.label) gap / 2 else gap
                }
                footer?.let {
                    canvas.withTranslation(margin.toFloat(), (height - margin - it.height).toFloat()) {
                        it.draw(this)
                    }
                }
                output(page).use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG write failed") }
                pages.add(page)
            } finally {
                bitmap.recycle()
            }
            slices.clear(); used = 0
        }
        fun append(layout: StaticLayout, question: Boolean, label: Boolean = false) {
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
                val slice = Slice(layout, line, end, question, label)
                slices.add(slice)
                used += slice.height + spacing
                line = end
                if (line < layout.lineCount) flush()
            }
        }
        if (title.isNotBlank()) append(makeLayout(title, bodySize * 1.28f, palette.ink, bold = true), false)
        for (block in blocks) {
            checkCancelled()
            val question = block.speaker == Speaker.USER
            val label = makeLayout(if (question) labels.user else labels.assistant, labelSize, palette.secondary, bold = true)
            val text = buildString {
                append(block.text)
                if (block.omittedImages != 0) {
                    if (isNotEmpty()) append("\n\n")
                    append(labels.imagesOmitted(block.omittedImages))
                }
            }
            val layout = makeLayout(text, bodySize, palette.ink)
            // Do not leave the speaker label alone at the foot of an image.
            if (used > 0 && label.height + gap / 2 + layout.getLineBottom(0) + gap > capacity - used) flush()
            append(label, question, label = true)
            append(layout, question)
        }
        flush()
        return pages.toList()
    }
}
