package io.github.mangi.eta.ui.components

import android.os.Build
import androidx.core.os.LocaleListCompat
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.LanguageSettingsRepository
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LanguagePreference(iconTint: Color = MiuixTheme.colorScheme.onBackground) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val configuration = LocalConfiguration.current
    val repository = remember(context.applicationContext) {
        LanguageSettingsRepository(context.applicationContext)
    }
    var selectedLocale by remember(repository, configuration) {
        mutableStateOf(repository.selectedLocale())
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                selectedLocale = repository.selectedLocale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locales = remember(repository) {
        repository.supportedLocales.sortedBy { it.getDisplayName(it).lowercase(it) }
    }
    val systemLabel = stringResource(R.string.settings_language_system)
    val labels = remember(locales, systemLabel) {
        listOf(systemLabel) + locales.map { locale ->
            locale.getDisplayName(locale).replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(locale) else it.toString()
            }
        }
    }
    val selectedIndex = selectedLocale?.let { selected ->
        locales.indexOfFirst { LocaleListCompat.matchesLanguageAndScript(it, selected) } + 1
    } ?: 0

    EtaDropdownPreference(
        title = stringResource(R.string.settings_language),
        items = labels.map { DropdownItem(text = it) },
        useWindow = false,
        selectedIndex = selectedIndex,
        startAction = { EtaPreferenceIcon(icon = EtaSymbols.Language, tint = iconTint) },
        onSelectedIndexChange = { index ->
            if (index in labels.indices) {
                val previous = selectedLocale
                repository.selectLocale(if (index == 0) null else locales[index - 1])
                selectedLocale = repository.selectedLocale()
                if (Build.VERSION.SDK_INT < 33 && previous != selectedLocale) activity?.recreate()
            }
        },
    )
}
