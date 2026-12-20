package com.anil.aimanager

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/** Small SRT parser with strict timestamp and duration validation. */
object SrtSubtitleParser {
    private val timestamp = Regex("""(\\d{2,}):(\\d{2}):(\\d{2})[,\.](\\d{3})""")

    fun parse(source: String, maxCues: Int = 2_000): List<SubtitleCue> {
        require(source.length <= 1_000_000) { "Subtitle file is too large" }
        val normalized = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.trim().split(Regex("\\n\\s*\\n"))
        val cues = mutableListOf<SubtitleCue>()
        for (block in blocks) {
            val lines = block.lines()
            val timeIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeIndex < 0) continue
            val parts = lines[timeIndex].split("-->")
            if (parts.size != 2) continue
            val start = parseTimestamp(parts[0].trim()) ?: continue
            val end = parseTimestamp(parts[1].trim().substringBefore(' ').trim()) ?: continue
            val text = lines.drop(timeIndex + 1).joinToString("\n").trim()
            if (text.isBlank() || end <= start) continue
            cues.add(SubtitleCue(start, end, text.take(500)))
            require(cues.size <= maxCues) { "Subtitle file contains too many cues" }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseTimestamp(value: String): Long? {
        val match = timestamp.matchEntire(value) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: return null
        val minutes = match.groupValues[2].toLongOrNull() ?: return null
        val seconds = match.groupValues[3].toLongOrNull() ?: return null
        val millis = match.groupValues[4].toLongOrNull() ?: return null
        if (minutes > 59 || seconds > 59) return null
        return (((hours * 60L + minutes) * 60L + seconds) * 1000L) + millis
    }
}
