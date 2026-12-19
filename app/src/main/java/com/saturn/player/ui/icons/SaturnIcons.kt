package com.saturn.player.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom thin-stroke (1.75 dp) vector icon set (docs/DESIGN.md §4).
 * Zero material-icons-extended dependency, zero emoji.
 */
object SaturnIcons {
    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private fun ImageVector.Builder.linePath(d: String, fill: Boolean = false) {
        path(
            fill = if (fill) SolidColor(Color.White) else null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            parseAndEmit(this, d)
        }
    }

    // Minimal SVG path subset emitter (M, L, H, V, Q, C, A-approx via curves, Z)
    private fun parseAndEmit(pb: androidx.compose.ui.graphics.vector.PathBuilder, d: String) {
        val tokens = Regex("[A-Za-z]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = ' '
        var cx = 0f
        var cy = 0f
        fun nextF(): Float = tokens[i++].toFloat()
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length == 1 && t[0].isLetter()) {
                cmd = t[0]
                i++
            }
            when (cmd) {
                'M' -> { cx = nextF(); cy = nextF(); pb.moveTo(cx, cy); cmd = 'L' }
                'L' -> { cx = nextF(); cy = nextF(); pb.lineTo(cx, cy) }
                'H' -> { cx = nextF(); pb.lineTo(cx, cy) }
                'V' -> { cy = nextF(); pb.lineTo(cx, cy) }
                'Q' -> { val x1 = nextF(); val y1 = nextF(); cx = nextF(); cy = nextF(); pb.quadTo(x1, y1, cx, cy) }
                'C' -> { val x1 = nextF(); val y1 = nextF(); val x2 = nextF(); val y2 = nextF(); cx = nextF(); cy = nextF(); pb.curveTo(x1, y1, x2, y2, cx, cy) }
                'Z', 'z' -> pb.close()
                else -> i++
            }
        }
    }

    private fun ImageVector.Builder.circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) {
        val k = 0.5522847f * r
        path(
            fill = if (fill) SolidColor(Color.White) else null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(cx, cy - r)
            curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
            curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
            curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
            curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
            close()
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("Play") { linePath("M8 5.5 L18.5 12 L8 18.5 Z", fill = true) }
    }
    val Pause: ImageVector by lazy {
        strokeIcon("Pause") {
            linePath("M8 6 H10.5 V18 H8 Z", fill = true)
            linePath("M13.5 6 H16 V18 H13.5 Z", fill = true)
        }
    }
    val Next: ImageVector by lazy {
        strokeIcon("Next") {
            linePath("M6 6 L14.5 12 L6 18 Z")
            linePath("M18 6 V18")
        }
    }
    val Previous: ImageVector by lazy {
        strokeIcon("Previous") {
            linePath("M18 6 L9.5 12 L18 18 Z")
            linePath("M6 6 V18")
        }
    }
    val Shuffle: ImageVector by lazy {
        strokeIcon("Shuffle") {
            linePath("M4 7 H7.5 L15.5 17 H20")
            linePath("M17.5 14.5 L20 17 L17.5 19.5")
            linePath("M4 17 H7.5 L10 13.8")
            linePath("M13 10.2 L15.5 7 H20")
            linePath("M17.5 4.5 L20 7 L17.5 9.5")
        }
    }
    val Repeat: ImageVector by lazy {
        strokeIcon("Repeat") {
            linePath("M17 4 L20 7 L17 10")
            linePath("M4 11 V9 Q4 7 6 7 H20")
            linePath("M7 20 L4 17 L7 14")
            linePath("M20 13 V15 Q20 17 18 17 H4")
        }
    }
    val RepeatOne: ImageVector by lazy {
        strokeIcon("RepeatOne") {
            linePath("M17 4 L20 7 L17 10")
            linePath("M4 11 V9 Q4 7 6 7 H20")
            linePath("M7 20 L4 17 L7 14")
            linePath("M20 13 V15 Q20 17 18 17 H4")
            linePath("M11.2 10.5 L12.4 9.5 V14.5")
        }
    }
    val Heart: ImageVector by lazy {
        strokeIcon("Heart") {
            linePath("M12 19.5 C7 16 4 13 4 9.2 C4 6.6 6 4.8 8.3 4.8 C10 4.8 11.3 5.7 12 7 C12.7 5.7 14 4.8 15.7 4.8 C18 4.8 20 6.6 20 9.2 C20 13 17 16 12 19.5 Z")
        }
    }
    val HeartFilled: ImageVector by lazy {
        strokeIcon("HeartFilled") {
            linePath("M12 19.5 C7 16 4 13 4 9.2 C4 6.6 6 4.8 8.3 4.8 C10 4.8 11.3 5.7 12 7 C12.7 5.7 14 4.8 15.7 4.8 C18 4.8 20 6.6 20 9.2 C20 13 17 16 12 19.5 Z", fill = true)
        }
    }
    val Queue: ImageVector by lazy {
        strokeIcon("Queue") {
            linePath("M4 6 H20")
            linePath("M4 11 H15")
            linePath("M4 16 H12")
            linePath("M16.5 14 L20 16 L16.5 18 Z")
        }
    }
    val Equalizer: ImageVector by lazy {
        strokeIcon("Equalizer") {
            linePath("M5 18 V12")
            linePath("M9.5 18 V6")
            linePath("M14 18 V10")
            linePath("M18.5 18 V14")
        }
    }
    val Sliders: ImageVector by lazy {
        strokeIcon("Sliders") {
            linePath("M6 4 V20")
            linePath("M12 4 V20")
            linePath("M18 4 V20")
            circle(6f, 10f, 2f, fill = true)
            circle(12f, 15f, 2f, fill = true)
            circle(18f, 8f, 2f, fill = true)
        }
    }
    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            circle(10.5f, 10.5f, 6f)
            linePath("M15.2 15.2 L20 20")
        }
    }
    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            circle(12f, 12f, 3.2f)
            circle(12f, 12f, 7.6f)
            linePath("M12 2.2 V4.4")
            linePath("M12 19.6 V21.8")
            linePath("M2.2 12 H4.4")
            linePath("M19.6 12 H21.8")
        }
    }
    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            linePath("M3.5 7.5 Q3.5 6 5 6 H9.5 L11.5 8 H19 Q20.5 8 20.5 9.5 V17.5 Q20.5 19 19 19 H5 Q3.5 19 3.5 17.5 Z")
        }
    }
    val Album: ImageVector by lazy {
        strokeIcon("Album") {
            circle(12f, 12f, 8f)
            circle(12f, 12f, 2.2f)
        }
    }
    val Artist: ImageVector by lazy {
        strokeIcon("Artist") {
            circle(12f, 8.2f, 3.5f)
            linePath("M5 19.2 C5 15.6 8.1 13.8 12 13.8 C15.9 13.8 19 15.6 19 19.2")
        }
    }
    val Playlist: ImageVector by lazy {
        strokeIcon("Playlist") {
            linePath("M4 7 H16")
            linePath("M4 12 H14")
            linePath("M4 17 H11")
            circle(17f, 17f, 2f)
            linePath("M19 17 V10 L21 10.8")
        }
    }
    val More: ImageVector by lazy {
        strokeIcon("More") {
            circle(6f, 12f, 1.2f, fill = true)
            circle(12f, 12f, 1.2f, fill = true)
            circle(18f, 12f, 1.2f, fill = true)
        }
    }
    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            linePath("M15 5 L8 12 L15 19")
        }
    }
    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            linePath("M6 6 L18 18")
            linePath("M18 6 L6 18")
        }
    }
    val Timer: ImageVector by lazy {
        strokeIcon("Timer") {
            circle(12f, 13f, 7f)
            linePath("M9.5 3.5 H14.5")
            linePath("M12 13 V9.5")
            linePath("M12 13 L14.8 14.5")
        }
    }
    val Speed: ImageVector by lazy {
        strokeIcon("Speed") {
            linePath("M4.5 16.5 C4.5 11.2 7.9 7.5 12 7.5 C16.1 7.5 19.5 11.2 19.5 16.5")
            linePath("M12 15 L15.8 10.2")
            circle(12f, 15.5f, 1.4f, fill = true)
        }
    }
    val Bluetooth: ImageVector by lazy {
        strokeIcon("Bluetooth") {
            linePath("M7 8 L16.5 16.2 L12 20 V4 L16.5 7.8 L7 16")
        }
    }
    val Headphones: ImageVector by lazy {
        strokeIcon("Headphones") {
            linePath("M4.5 14.5 V12 C4.5 7.8 7.8 4.5 12 4.5 C16.2 4.5 19.5 7.8 19.5 12 V14.5")
            linePath("M4.5 13 H7.2 V19 H5.5 Q4.5 19 4.5 18 Z")
            linePath("M19.5 13 H16.8 V19 H18.5 Q19.5 19 19.5 18 Z")
        }
    }
    val Speaker: ImageVector by lazy {
        strokeIcon("Speaker") {
            linePath("M6 9.5 H9.5 L14 5.5 V18.5 L9.5 14.5 H6 Z")
            linePath("M16.8 9.2 C18 10.7 18 13.3 16.8 14.8")
            linePath("M19.2 6.8 C21.3 9.7 21.3 14.3 19.2 17.2")
        }
    }
    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            linePath("M4 11 L12 4.5 L20 11")
            linePath("M6.5 10 V19 H17.5 V10")
        }
    }
    val Library: ImageVector by lazy {
        strokeIcon("Library") {
            linePath("M5 5 V19")
            linePath("M10 5 V19")
            linePath("M15 6 L19.5 18.5")
        }
    }
    val SaturnDisc: ImageVector by lazy {
        strokeIcon("SaturnDisc") {
            circle(12f, 12f, 4.6f)
            linePath("M2.8 14.6 C2.2 12.6 6.2 9.8 11.4 8.4 C16.6 7 21 7.6 21.2 9.4 C21.4 11.4 17.8 14.2 12.6 15.6 C7.4 17 3.2 16.6 2.8 14.6 Z")
        }
    }
    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            linePath("M12 5 V19")
            linePath("M5 12 H19")
        }
    }
    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            linePath("M5 7 H19")
            linePath("M9 7 V5 H15 V7")
            linePath("M7 7 L8 19 H16 L17 7")
        }
    }
    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            linePath("M5 12.5 L9.8 17.2 L19 7")
        }
    }
    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            linePath("M9 6 L15 12 L9 18")
        }
    }
    val Car: ImageVector by lazy {
        strokeIcon("Car") {
            linePath("M4.5 14 L6.5 8.5 H17.5 L19.5 14 V18 H17.5 V16 H6.5 V18 H4.5 Z")
            circle(7.8f, 13.8f, 1.1f, fill = true)
            circle(16.2f, 13.8f, 1.1f, fill = true)
        }
    }
    val Lyrics: ImageVector by lazy {
        strokeIcon("Lyrics") {
            linePath("M5 6.5 H19")
            linePath("M5 11.5 H15.5")
            linePath("M5 16.5 H12.5")
        }
    }
    val Menu: ImageVector by lazy {
        strokeIcon("Menu") {
            linePath("M4 7 H20")
            linePath("M4 12 H16")
            linePath("M4 17 H20")
        }
    }
    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            circle(6f, 12f, 2.2f)
            circle(18f, 6f, 2.2f)
            circle(18f, 18f, 2.2f)
            linePath("M8 11 L16 7")
            linePath("M8 13 L16 17")
        }
    }
    val Star: ImageVector by lazy {
        strokeIcon("Star") {
            linePath("M12 3.5 L14.7 9 L20.8 9.9 L16.4 14.2 L17.4 20.2 L12 17.4 L6.6 20.2 L7.6 14.2 L3.2 9.9 L9.3 9 Z")
        }
    }
    val StarFilled: ImageVector by lazy {
        strokeIcon("StarFilled") {
            linePath("M12 3.5 L14.7 9 L20.8 9.9 L16.4 14.2 L17.4 20.2 L12 17.4 L6.6 20.2 L7.6 14.2 L3.2 9.9 L9.3 9 Z", fill = true)
        }
    }
    val Scan: ImageVector by lazy {
        strokeIcon("Scan") {
            linePath("M4 9 V5 H8")
            linePath("M16 5 H20 V9")
            linePath("M20 15 V19 H16")
            linePath("M8 19 H4 V15")
            linePath("M6 12 H18")
        }
    }
    val Backup: ImageVector by lazy {
        strokeIcon("Backup") {
            linePath("M6 18 H18 Q20 18 20 16 V13")
            linePath("M4 13 V16 Q4 18 6 18")
            linePath("M12 4 V14")
            linePath("M8.5 10.5 L12 14 L15.5 10.5")
        }
    }
    val Wifi: ImageVector by lazy {
        strokeIcon("Wifi") {
            linePath("M3.5 9 C8.5 5 15.5 5 20.5 9")
            linePath("M6.5 12.5 C9.8 10 14.2 10 17.5 12.5")
            linePath("M9.8 16 C11 15 13 15 14.2 16")
            circle(12f, 19f, 0.9f, fill = true)
        }
    }
    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            circle(12f, 12f, 8.2f)
            linePath("M12 11 V16.5")
            circle(12f, 7.8f, 0.8f, fill = true)
        }
    }
    val Power: ImageVector by lazy {
        strokeIcon("Power") {
            linePath("M12 3.5 V11.5")
            linePath("M7.2 6.8 C4.6 8.8 4 12.5 5.8 15.6 C7.6 18.7 11.4 20 14.7 18.7 C18.2 17.3 19.9 13.4 18.6 9.8 C18 8.3 17 7.1 15.8 6.3")
        }
    }
    val Palette: ImageVector by lazy {
        strokeIcon("Palette") {
            circle(12f, 12f, 8.2f)
            circle(9f, 9.5f, 1f, fill = true)
            circle(14.5f, 8.5f, 1f, fill = true)
            circle(16f, 13f, 1f, fill = true)
            circle(10f, 15f, 1f, fill = true)
        }
    }
    val AudioFile: ImageVector by lazy {
        strokeIcon("AudioFile") {
            linePath("M6 3.5 H14 L18.5 8 V20.5 H6 Z")
            linePath("M14 3.5 V8 H18.5")
            circle(10.5f, 16f, 1.5f)
            linePath("M12 16 V11.5 L15 10.5")
        }
    }
    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            linePath("M6 15 V10 C6 6.7 8.7 4 12 4 C15.3 4 18 6.7 18 10 V15 L20 17 H4 Z")
            linePath("M10 17 C10 18.5 10.9 19.5 12 19.5 C13.1 19.5 14 18.5 14 17")
        }
    }
    val Code: ImageVector by lazy {
        strokeIcon("Code") {
            linePath("M8.5 8 L4.5 12 L8.5 16")
            linePath("M15.5 8 L19.5 12 L15.5 16")
            linePath("M13.5 6 L10.5 18")
        }
    }
    val Sort: ImageVector by lazy {
        strokeIcon("Sort") {
            linePath("M4 7 H20")
            linePath("M4 12 H15")
            linePath("M4 17 H10")
        }
    }
    val GridView: ImageVector by lazy {
        strokeIcon("GridView") {
            linePath("M4 4 H10 V10 H4 Z")
            linePath("M14 4 H20 V10 H14 Z")
            linePath("M4 14 H10 V20 H4 Z")
            linePath("M14 14 H20 V20 H14 Z")
        }
    }
    val ListView: ImageVector by lazy {
        strokeIcon("ListView") {
            linePath("M8 6 H20")
            linePath("M8 12 H20")
            linePath("M8 18 H20")
            circle(4.5f, 6f, 0.8f, fill = true)
            circle(4.5f, 12f, 0.8f, fill = true)
            circle(4.5f, 18f, 0.8f, fill = true)
        }
    }
    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            linePath("M19 8 C17.5 5.4 14.9 4 12 4 C7.6 4 4 7.6 4 12")
            linePath("M19 4 V8 H15")
            linePath("M5 16 C6.5 18.6 9.1 20 12 20 C16.4 20 20 16.4 20 12")
            linePath("M5 20 V16 H9")
        }
    }
    val Sparkles: ImageVector by lazy {
        strokeIcon("Sparkles") {
            linePath("M12 3.5 L13.6 9.4 L19.5 11 L13.6 12.6 L12 18.5 L10.4 12.6 L4.5 11 L10.4 9.4 Z")
            linePath("M18.5 4.5 V7.5")
            linePath("M17 6 H20")
        }
    }
    val Genre: ImageVector by lazy {
        strokeIcon("Genre") {
            circle(7.5f, 17f, 2.5f)
            circle(16.5f, 15f, 2.5f)
            linePath("M10 17 V6 L19 4 V15")
            linePath("M10 10 L19 8")
        }
    }
    val Minus: ImageVector by lazy {
        strokeIcon("Minus") {
            linePath("M6 12 H18")
        }
    }
    val Expand: ImageVector by lazy {
        strokeIcon("Expand") {
            linePath("M4 9 V4 H9")
            linePath("M20 9 V4 H15")
            linePath("M4 15 V20 H9")
            linePath("M20 15 V20 H15")
        }
    }
}

