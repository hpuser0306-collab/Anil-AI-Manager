package com.anil.aimanager

import java.util.Locale
import kotlin.math.roundToLong

/** Millisecond-safe timeline time parsing and formatting. */
object TimelineTime {
    fun parseMillis(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val parts = value.split(':')
        val seconds = when (parts.size) {
            1 -> parts[0].toDoubleOrNull()
            2 -> {
                val minutes = parts[0].toLongOrNull() ?: return null
                val secondPart = parts[1].toDoubleOrNull() ?: return null
                if (minutes < 0 || secondPart < 0.0 || secondPart >= 60.0) return null
                minutes * 60.0 + secondPart
            }
            3 -> {
                val hours = parts[0].toLongOrNull() ?: return null
                val minutes = parts[1].toLongOrNull() ?: return null
                val secondPart = parts[2].toDoubleOrNull() ?: return null
                if (hours < 0 || minutes !in 0..59 || secondPart < 0.0 || secondPart >= 60.0) return null
                hours * 3600.0 + minutes * 60.0 + secondPart
            }
            else -> return null
        } ?: return null
        if (!seconds.isFinite() || seconds < 0.0 || seconds > Long.MAX_VALUE / 1000.0) return null
        return (seconds * 1000.0).roundToLong()
    }

    fun formatMillis(milliseconds: Long): String =
        String.format(Locale.US, "%.3f", milliseconds.coerceAtLeast(0L) / 1000.0)
}
