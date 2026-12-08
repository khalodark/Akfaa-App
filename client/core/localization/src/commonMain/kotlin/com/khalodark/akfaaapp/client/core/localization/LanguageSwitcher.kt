package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.language_arabic
import com.khalodark.akfaaapp.client.core.localization.resources.language_english
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Chips for switching the in-app language. Each language name is shown in its own language. */
@Composable
fun LanguageSwitcher(
    modifier: Modifier = Modifier,
    viewModel: LanguageSwitchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.languages.forEach { language ->
            FilterChip(
                selected = language == state.selected,
                onClick = { viewModel.onEvent(LanguageSwitchEvent.LanguageChosen(language)) },
                label = { Text(stringResource(language.displayName)) },
            )
        }
    }
}

/**
 * A text button offering the language that is not showing now, named in its own language (design
 * page 1, top corner). [icon] is drawn before the name. A Hebrew phone shows English, so it offers Arabic.
 */
@Composable
fun LanguageToggle(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = {},
    viewModel: LanguageSwitchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val showing = AppLanguage.effective(state.selected, LocalAppLocale.current)
    val offered = AppLanguage.entries[(showing.ordinal + 1) % AppLanguage.entries.size]
    TextButton(onClick = { viewModel.onEvent(LanguageSwitchEvent.LanguageChosen(offered)) }, modifier = modifier) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(stringResource(offered.displayName))
    }
}

private val AppLanguage.displayName: StringResource
    get() = when (this) {
        AppLanguage.English -> Res.string.language_english
        AppLanguage.Arabic -> Res.string.language_arabic
    }
