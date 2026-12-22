package com.clean.twitterdownload.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Clean 1.5px stroke Lucide-style vector icons matching Jiumi's icon language (zero extra icon-library bloat).
 */
object AppIcons {
    // Download arrow into tray
    val Download: ImageVector by lazy {
        outlineIcon(
            "Download",
            "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
            "M7 10l5 5 5-5",
            "M12 15V3"
        )
    }

    // Gallery / Image grid
    val Gallery: ImageVector by lazy {
        outlineIcon(
            "Gallery",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
            "M6.5 8.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0z",
            "M21 15l-3.086-3.086a2 2 0 0 0-2.828 0L6 21"
        )
    }

    // Settings gear
    val Settings: ImageVector by lazy {
        outlineIcon(
            "Settings",
            "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915",
            "M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0Z"
        )
    }

    // Clipboard paste
    val Clipboard: ImageVector by lazy {
        outlineIcon(
            "Clipboard",
            "M9 2h6a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1z",
            "M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"
        )
    }

    // Link chain
    val Link: ImageVector by lazy {
        outlineIcon(
            "Link",
            "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
            "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"
        )
    }

    // Key / Cookie auth
    val Key: ImageVector by lazy {
        outlineIcon(
            "Key",
            "M15.5 7.5l2.3 2.3a1 1 0 0 0 1.4 0l2.1-2.1a1 1 0 0 0 0-1.4L19 4",
            "M21 2l-9.6 9.6",
            "M2,15.5a5.5,5.5 0 1,0 11,0a5.5,5.5 0 1,0 -11,0Z"
        )
    }

    // Folder / Storage
    val Folder: ImageVector by lazy {
        outlineIcon(
            "Folder",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"
        )
    }

    // Video film / play
    val Video: ImageVector by lazy {
        outlineIcon(
            "Video",
            "M5 3l14 9-14 9V3z"
        )
    }

    // Shield / Privacy
    val Shield: ImageVector by lazy {
        outlineIcon(
            "Shield",
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"
        )
    }

    // Sparkles / Auto merge
    val Merge: ImageVector by lazy {
        outlineIcon(
            "Merge",
            "M8 6l4 4 4-4",
            "M12 10v10",
            "M4 4h4",
            "M16 4h4"
        )
    }

    // Moon / Appearance
    val Moon: ImageVector by lazy {
        outlineIcon(
            "Moon",
            "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"
        )
    }

    // Checkmark
    val Check: ImageVector by lazy {
        outlineIcon(
            "Check",
            "M20 6L9 17l-5-5"
        )
    }

    // Close X
    val Close: ImageVector by lazy {
        outlineIcon(
            "Close",
            "M18 6L6 18",
            "M6 6l12 12"
        )
    }

    // Chevron right
    val ChevronRight: ImageVector by lazy {
        outlineIcon(
            "ChevronRight",
            "M9 18l6-6-6-6"
        )
    }

    // External share / open
    val ExternalLink: ImageVector by lazy {
        outlineIcon(
            "ExternalLink",
            "M15 3h6v6",
            "M10 14L21 3",
            "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"
        )
    }

    // Trash / Delete
    val Trash: ImageVector by lazy {
        outlineIcon(
            "Trash",
            "M10 11v6",
            "M14 11v6",
            "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
            "M3 6h18",
            "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"
        )
    }
}

private fun outlineIcon(
    name: String,
    vararg paths: String,
    autoMirror: Boolean = false
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = autoMirror
).apply {
    paths.forEach { data ->
        addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }
}.build()
