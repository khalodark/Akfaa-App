package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The few outline icons the screens need so far, drawn on a 24-unit grid with 2-unit strokes in the
 * style of the design. Hand-made, so no icon library is needed. Tint them with `Icon(tint = …)`.
 */
object AkfaaIcons {
    /** Back; mirrored automatically in right-to-left layouts. */
    val ArrowBack: ImageVector by lazy { outline("arrow_back", "M20 12H4M11 5l-7 7 7 7", autoMirror = true) }

    /** A telephone handset. */
    val Phone: ImageVector by lazy {
        outline(
            "phone",
            "M5 4h3.5l1.5 4.5-2.3 1.4a11 11 0 0 0 6.4 6.4l1.4-2.3L20 15.5V19a1 1 0 0 1-1 1A16 16 0 0 1 4 5a1 1 0 0 1 1-1z",
        )
    }

    /** A globe, for the language switch. */
    val Language: ImageVector by lazy {
        outline("language", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M3 12h18M12 3c-3 3.2-3 14.8 0 18M12 3c3 3.2 3 14.8 0 18")
    }

    /** A wrench: the brand tile on sign-in. */
    val Wrench: ImageVector by lazy {
        outline("wrench", "M14.5 6.5a4 4 0 0 0 5 5l-9 9a2.1 2.1 0 0 1-3-3l9-9a4 4 0 0 1-2-2zM14.5 6.5l3-3a4 4 0 0 1 3 3l-3 3")
    }

    /** A clock: waiting time. */
    val Schedule: ImageVector by lazy { outline("schedule", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7v5l3 2") }

    /** A shield with a check: safety notes. */
    val Shield: ImageVector by lazy {
        outline("shield", "M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6zM9 12l2 2 4-4")
    }

    private fun outline(name: String, pathData: String, autoMirror: Boolean = false): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        ).addPath(
            pathData = addPathNodes(pathData),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
