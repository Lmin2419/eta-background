package io.github.mangi.eta.ui.screens.characters

import io.github.mangi.eta.ui.components.EtaFormPage
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

private const val BLOCK_SIZE = 2048

/** Bound each text layout while preserving every UTF-16 code point at block boundaries. */
internal fun characterTextBlock(text: String, block: Int): String {
    fun boundary(offset: Int): Int {
        if (offset <= 0 || offset >= text.length) return offset.coerceIn(0, text.length)
        // Prefer a nearby paragraph or word break before cutting a continuous passage.
        for (i in offset downTo offset - 100) {
            if (text[i - 1].isWhitespace()) return i
        }
        return if (text[offset].isLowSurrogate() && text[offset - 1].isHighSurrogate()) offset - 1 else offset
    }
    return text.substring(boundary(block * BLOCK_SIZE), boundary((block + 1) * BLOCK_SIZE))
}

@Composable
internal fun CharacterReaderDialog(title: String, text: String, onDismiss: () -> Unit) {
    EtaFormPage(show = true, title = title, onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxSize()) {
            items((text.length + BLOCK_SIZE - 1) / BLOCK_SIZE) { index ->
                Text(characterTextBlock(text, index), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
            }
        }
    }
}
