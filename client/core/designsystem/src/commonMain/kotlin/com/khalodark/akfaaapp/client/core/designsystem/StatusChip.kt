package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The colour families of status chips (design PDF, page 4: On the way, Working, Pending, Cancelled). */
enum class StatusTone { Pending, Working, OnTheWay, Finished, Cancelled }

/** Background and text colour of one status chip. */
data class StatusChipColors(val container: Color, val content: Color)

/**
 * Colours for [tone]. The design gives no hex for the amber "Pending" chip: #FFDDB3 / #5D4200 were
 * sampled from page 4. "Finished" is not on that page and uses the neutral surface roles.
 */
fun statusChipColors(tone: StatusTone, scheme: ColorScheme): StatusChipColors = when (tone) {
    StatusTone.OnTheWay -> StatusChipColors(scheme.tertiaryContainer, scheme.onTertiaryContainer)
    StatusTone.Working -> StatusChipColors(scheme.primaryContainer, scheme.onPrimaryContainer)
    StatusTone.Pending -> StatusChipColors(PendingContainer, OnPendingContainer)
    StatusTone.Finished -> StatusChipColors(scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
    StatusTone.Cancelled -> StatusChipColors(scheme.errorContainer, scheme.onErrorContainer)
}

private val PendingContainer = Color(0xFFFFDDB3)
private val OnPendingContainer = Color(0xFF5D4200)

/** A small rounded label showing a status in its tone. */
@Composable
fun StatusChip(text: String, tone: StatusTone, modifier: Modifier = Modifier) {
    val colors = statusChipColors(tone, MaterialTheme.colorScheme)
    Surface(modifier, shape = MaterialTheme.shapes.small, color = colors.container, contentColor = colors.content) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}
