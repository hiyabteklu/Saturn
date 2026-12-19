package com.saturn.player.data

/** Pure Kotlin M3U / M3U8 playlist parser and writer (no Android dependencies). */
object M3uParser {
    data class Entry(
        val uri: String,
        val title: String? = null,
        val durationSec: Int = -1
    )

    fun parse(content: String): List<Entry> {
        val entries = mutableListOf<Entry>()
        var pendingTitle: String? = null
        var pendingDuration = -1

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTM3U", ignoreCase = true)) continue

            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val body = line.substringAfter(':')
                val commaIdx = body.indexOf(',')
                if (commaIdx >= 0) {
                    pendingDuration = body.substring(0, commaIdx).trim().toIntOrNull() ?: -1
                    pendingTitle = body.substring(commaIdx + 1).trim().ifEmpty { null }
                } else {
                    pendingDuration = body.trim().toIntOrNull() ?: -1
                    pendingTitle = null
                }
                continue
            }

            if (line.startsWith("#")) continue

            entries.add(Entry(uri = line, title = pendingTitle, durationSec = pendingDuration))
            pendingTitle = null
            pendingDuration = -1
        }
        return entries
    }

    fun export(tracks: List<Track>): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        for (t in tracks) {
            val durSec = (t.durationMs / 1000L).toInt().coerceAtLeast(-1)
            val label = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
            sb.appendLine("#EXTINF:$durSec,$label")
            sb.appendLine(t.uri)
        }
        return sb.toString()
    }
}
