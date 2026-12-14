package ir.seros.ailin2.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object AvaIcons {
    private inline fun icon(name: String, pathBlock: androidx.compose.ui.graphics.vector.ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(pathBlock).build()
    }

    private fun ImageVector.Builder.fillPath(pathData: String) {
        // Parse standard SVG M/L/H/V/C/Q/Z commands or simple Compose PathNodes via addPath?
        // Actually Compose PathParser is in androidx.compose.ui.graphics.vector.PathParser!
        addPath(
            pathData = androidx.compose.ui.graphics.vector.addPathNodes(pathData),
            fill = SolidColor(Color.Black),
        )
    }

    val RecordVoiceOver: ImageVector by lazy {
        icon("RecordVoiceOver") {
            fillPath("M9,13a4,4 0 1,0 0,-8a4,4 0 0,0 0,8zM9,15c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4zM16.76,5.36l-1.68,1.69c0.84,1.18 0.84,2.71 0,3.89l1.68,1.69c2.02,-2.02 2.02,-5.07 0,-7.27zM20.07,2l-1.63,1.63c2.77,3.02 2.77,7.56 0,10.74L20.07,16c3.9,-3.89 3.91,-9.95 0,-14z")
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            fillPath("M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z")
        }
    }

    val Book: ImageVector by lazy {
        icon("Book") {
            fillPath("M18,2H6c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,4h5v8l-2.5,-1.5L6,12V4z")
        }
    }

    val VolumeUp: ImageVector by lazy {
        icon("VolumeUp") {
            fillPath("M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z")
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            fillPath("M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            fillPath("M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z")
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            fillPath("M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z")
        }
    }

    val Upload: ImageVector by lazy {
        icon("Upload") {
            fillPath("M9,16h6v-6h4l-7,-7 -7,7h4zM5,18h14v2H5z")
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            fillPath("M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
        }
    }

    val SettingsVoice: ImageVector by lazy {
        icon("SettingsVoice") {
            fillPath("M7,24h2v-2H7v2zM12,13c1.66,0 2.99,-1.34 2.99,-3L15,4c0,-1.66 -1.34,-3 -3,-3S9,2.34 9,4v6c0,1.66 1.34,3 3,3zM11,24h2v-2h-2v2zM15,24h2v-2h-2v2zM19,10h-1.7c0,3 -2.54,5.1 -5.3,5.1S6.7,13 6.7,10H5c0,3.41 2.72,6.23 6,6.72V20h2v-3.28c3.28,-0.49 6,-3.31 6,-6.72z")
        }
    }

    val PlayArrow: ImageVector by lazy {
        icon("PlayArrow") {
            fillPath("M8,5v14l11,-7z")
        }
    }

    val Stop: ImageVector by lazy {
        icon("Stop") {
            fillPath("M6,6h12v12H6z")
        }
    }

    val ContentPaste: ImageVector by lazy {
        icon("ContentPaste") {
            fillPath("M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2H5c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM12,2c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1 0.45,-1 1,-1zM19,20H5V4h2v3h10V4h2v16z")
        }
    }

    val Save: ImageVector by lazy {
        icon("Save") {
            fillPath("M17,3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V7l-4,-4zM12,19c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3zM15,9H5V5h10v4z")
        }
    }

    val DeleteSweep: ImageVector by lazy {
        icon("DeleteSweep") {
            fillPath("M15,16h4v2h-4zM15,8h7v2h-7zM15,12h6v2h-6zM3,18c0,1.1 0.9,2 2,2h6c1.1,0 2,-0.9 2,-2V8H3v10zM14,5h-3l-1,-1H6L5,5H2v2h12z")
        }
    }

    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            fillPath("M16.59,8.59L12,13.17 7.41,8.59 6,10l6,6 6,-6z")
        }
    }

    val ExpandLess: ImageVector by lazy {
        icon("ExpandLess") {
            fillPath("M12,8l-6,6 1.41,1.41L12,10.83l4.59,4.58L18,14z")
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            fillPath("M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z")
        }
    }

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            fillPath("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z")
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            fillPath("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM13,17h-2v-6h2v6zM13,9h-2V7h2v2z")
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            fillPath("M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
        }
    }

    val Remove: ImageVector by lazy {
        icon("Remove") {
            fillPath("M19,13H5v-2h14v2z")
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            fillPath("M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
        }
    }
}
