package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * The AkfaaApp Material 3 theme. Typography uses the platform default (Roboto on Android) until the
 * Latin and Arabic font files are chosen.
 */
@Composable
fun AkfaaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = akfaaLightColorScheme(),
        shapes = AkfaaShapes,
        content = content,
    )
}
