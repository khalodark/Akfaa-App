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

    /** A house: the Home tab. */
    val Home: ImageVector by lazy { outline("home", "M4 10.5L12 4l8 6.5V20h-5v-6h-6v6H4z") }

    /** A map pin: the Nearby tab and addresses. */
    val Place: ImageVector by lazy { outline("place", "M12 21s-6-5.5-6-11a6 6 0 0 1 12 0c0 5.5-6 11-6 11zM12 8a2 2 0 1 0 0 4a2 2 0 1 0 0-4") }

    /** A bulleted list: the Requests tab; mirrored in right-to-left layouts. */
    val List: ImageVector by lazy { outline("list", "M9 6h11M9 12h11M9 18h11M4 6h.01M4 12h.01M4 18h.01", autoMirror = true) }

    /** A person: the Profile tab. */
    val Person: ImageVector by lazy { outline("person", "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8M4 20c0-3.5 3.6-6 8-6s8 2.5 8 6") }

    /** A fridge: the Fridge service. */
    val Fridge: ImageVector by lazy { outline("fridge", "M7 3h10a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM6 10h12M9 6v2M9 13v3") }

    /** A front-loading washing machine: the Washer service. */
    val Washer: ImageVector by lazy { outline("washer", "M6 3h12a1 1 0 0 1 1 1v16a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1zM12 9a4 4 0 1 0 0 8a4 4 0 1 0 0-8M8 6h.01M11 6h.01") }

    /** A wall air conditioner: the AC service. */
    val AirConditioner: ImageVector by lazy { outline("ac", "M4 5h16a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM7 9h10M8 15l-1 3M12 15v3M16 15l1 3") }

    /** A water drop: the Plumbing service. */
    val Drop: ImageVector by lazy { outline("drop", "M12 3s6 6.5 6 11a6 6 0 0 1-12 0c0-4.5 6-11 6-11z") }

    /** A lightning bolt: the Electrical service. */
    val Bolt: ImageVector by lazy { outline("bolt", "M13 3L5 14h6l-1 7 8-11h-6z") }

    /** A chat bubble: Track & chat. */
    val Chat: ImageVector by lazy { outline("chat", "M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H10l-4 3v-3H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", autoMirror = true) }

    /** A paper plane: send a chat message. Mirrored in Arabic and Hebrew so it points forward. */
    val Send: ImageVector by lazy { outline("send", "M4 12L20 4l-6 16-3-7zM11 13l9-9", autoMirror = true) }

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
