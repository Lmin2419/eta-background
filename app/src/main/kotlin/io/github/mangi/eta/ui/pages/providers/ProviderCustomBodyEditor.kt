package io.github.mangi.eta.ui.pages.providers

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.CustomBodyFilter
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val CUSTOM_BODY_PLACEHOLDER = "{\"temperature\": 0.7}"

internal fun customBodyValidationMessage(
    context: Context,
    rawJson: String,
): String? = when (val parsed = CustomBodyFilter.parseJsonObject(rawJson)) {
    is CustomBodyFilter.ParseResult.Valid -> null
    is CustomBodyFilter.ParseResult.Invalid -> customBodyErrorMessage(context, parsed.error)
}

internal fun customBodyErrorMessage(
    context: Context,
    error: CustomBodyFilter.CustomBodyValidationError,
): String = when (error) {
    CustomBodyFilter.CustomBodyValidationError.TooLarge ->
        context.getString(R.string.provider_i18n_custom_body_err_too_large)
    CustomBodyFilter.CustomBodyValidationError.InvalidJson ->
        context.getString(R.string.provider_i18n_custom_body_err_invalid_json)
    CustomBodyFilter.CustomBodyValidationError.NotJsonObject ->
        context.getString(R.string.provider_i18n_custom_body_err_not_object)
    CustomBodyFilter.CustomBodyValidationError.BlankKey ->
        context.getString(R.string.provider_i18n_custom_body_err_blank_key)
    is CustomBodyFilter.CustomBodyValidationError.ProtectedKey ->
        context.getString(R.string.provider_i18n_custom_body_err_protected_key, error.key)
}

/** 服务商详情页：和「自定义请求头」同一种折叠卡片。 */
internal fun LazyListScope.providerCustomBodyEditor(
    customBodyJson: String,
    onCustomBodyJsonChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    @StringRes summaryRes: Int = R.string.provider_i18n_custom_body_summary,
    thinkingEnabled: Boolean = true,
    enabled: Boolean = true,
) {
    item(key = "custom_body") {
        ProviderSection(title = stringResource(R.string.provider_i18n_custom_body)) {
            ProviderCustomBodyRows(
                customBodyJson = customBodyJson,
                onCustomBodyJsonChange = onCustomBodyJsonChange,
                expanded = expanded,
                onExpandedChange = onExpandedChange,
                summary = stringResource(summaryRes),
                thinkingEnabled = thinkingEnabled,
                enabled = enabled,
            )
        }
    }
}

/**
 * 折叠行 + 展开后的多行 JSON 输入框。服务商卡片里和模型编辑页（不套卡片，[contentInset] 为 0）共用。
 */
@Composable
internal fun ColumnScope.ProviderCustomBodyRows(
    customBodyJson: String,
    onCustomBodyJsonChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    summary: String = stringResource(R.string.provider_i18n_custom_body_summary),
    thinkingEnabled: Boolean = true,
    enabled: Boolean = true,
    contentInset: Dp = 16.dp,
    title: String? = null,
) {
    val context = LocalContext.current
    val parsed = remember(customBodyJson) { CustomBodyFilter.parseJsonObject(customBodyJson) }
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "customBodyChevron")
    val countTitle = when (parsed) {
        is CustomBodyFilter.ParseResult.Valid -> if (parsed.entries.isEmpty()) {
            stringResource(R.string.provider_i18n_custom_body_unset)
        } else {
            pluralStringResource(R.plurals.provider_i18n_custom_body_count, parsed.entries.size, parsed.entries.size)
        }
        is CustomBodyFilter.ParseResult.Invalid -> stringResource(R.string.provider_i18n_custom_body_invalid_title)
    }
    EtaPreference(
        title = title?.let { "$it · $countTitle" } ?: countTitle,
        titleColor = if (parsed is CustomBodyFilter.ParseResult.Invalid) {
            BasicComponentColors(color = StatusError, disabledColor = StatusError)
        } else {
            BasicComponentDefaults.titleColor()
        },
        summary = summary,
        enabled = enabled,
        endActions = {
            Icon(
                imageVector = EtaSymbols.KeyboardArrowDown,
                contentDescription = stringResource(if (expanded) R.string.speech_collapse else R.string.speech_expand),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.rotate(chevronRotation),
            )
        },
        onClick = { onExpandedChange(!expanded) },
    )
    if (!expanded) return
    val formatted = remember(parsed) {
        (parsed as? CustomBodyFilter.ParseResult.Valid)
            ?.entries
            ?.takeIf { it.isNotEmpty() }
            ?.let(CustomBodyFilter::formatJsonObject)
    }
    val errorMessage = (parsed as? CustomBodyFilter.ParseResult.Invalid)?.let { customBodyErrorMessage(context, it.error) }
    val hasThinkingKeys = (parsed as? CustomBodyFilter.ParseResult.Valid)?.hasThinkingKeys == true
    val helperText = when {
        errorMessage != null -> errorMessage
        hasThinkingKeys && !thinkingEnabled -> stringResource(R.string.provider_i18n_custom_body_thinking_disabled_hint)
        hasThinkingKeys -> stringResource(R.string.provider_i18n_custom_body_thinking_hint)
        else -> stringResource(R.string.provider_i18n_custom_body_hint)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = contentInset, top = 4.dp, end = contentInset, bottom = contentInset),
    ) {
        EtaTextField(
            value = customBodyJson,
            onValueChange = onCustomBodyJsonChange,
            enabled = enabled,
            minLines = 4,
            maxLines = 12,
            textStyle = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace),
            label = CUSTOM_BODY_PLACEHOLDER,
            useLabelAsPlaceholder = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = helperText,
            style = EtaTheme.type.footnote,
            color = if (errorMessage != null) StatusError else EtaTheme.colors.textSecondary,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
    }
    if (formatted != null && formatted != customBodyJson.trim()) {
        EtaPreferenceDivider(hasLeading = false)
        EtaPreference(
            title = stringResource(R.string.provider_i18n_custom_body_format),
            titleColor = BasicComponentColors(
                color = EtaTheme.colors.accent,
                disabledColor = MiuixTheme.colorScheme.disabledOnSurface,
            ),
            enabled = enabled,
            onClick = { onCustomBodyJsonChange(formatted) },
        )
    }
}
