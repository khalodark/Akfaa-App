package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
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

private val AppLanguage.displayName: StringResource
    get() = when (this) {
        AppLanguage.English -> Res.string.language_english
        AppLanguage.Arabic -> Res.string.language_arabic
    }
