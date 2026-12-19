package com.saturn.player.data

/** Pure Kotlin LRC synced lyrics parser and active-line lookup (no Android dependencies). */
object LrcParser {
    private val timeTagRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(content: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        var offsetMs = 0L

        for (raw in content.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue

            if (line.startsWith("[offset:", ignoreCase = true) && line.endsWith("]")) {
                offsetMs = line.substring(8, line.length - 1).trim().toLongOrNull() ?: 0L
                continue
            }

            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            val text = line.replace(timeTagRegex, "").trim()
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = m.groupValues[3]
                val ms = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                val ts = (min * 60_000L + sec * 1_000L + ms + offsetMs).coerceAtLeast(0L)
                lines.add(LyricLine(timeMs = ts, text = text))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    /** Returns the index of the active lyric line for [positionMs], or -1 if before first line. */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.size - 1
        var best = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return best
    }
}
