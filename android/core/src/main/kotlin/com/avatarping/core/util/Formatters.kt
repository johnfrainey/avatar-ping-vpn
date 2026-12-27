package com.avatarping.core.util

import java.util.Locale

object Formatters {
    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe >= gb -> String.format(Locale.US, "%.2f GB", safe / gb)
            safe >= mb -> String.format(Locale.US, "%.2f MB", safe / mb)
            safe >= kb -> String.format(Locale.US, "%.1f KB", safe / kb)
            else -> "$safe B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val seconds = safe % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun countryCodeToFlagEmoji(countryCode: String?): String {
        if (countryCode.isNullOrBlank() || countryCode.length != 2) return ""
        val upper = countryCode.uppercase(Locale.US)
        val first = upper[0]
        val second = upper[1]
        if (first !in 'A'..'Z' || second !in 'A'..'Z') return ""
        val firstCp = 0x1F1E6 + (first - 'A')
        val secondCp = 0x1F1E6 + (second - 'A')
        return String(Character.toChars(firstCp)) + String(Character.toChars(secondCp))
    }

    fun inferCountryCodeFromName(name: String): String? {
        val normalized = name.lowercase(Locale.US)
        val mapping = listOf(
            "germany" to "DE", "frankfurt" to "DE", "berlin" to "DE", "آلمان" to "DE",
            "netherlands" to "NL", "amsterdam" to "NL", "هلند" to "NL",
            "united kingdom" to "GB", "london" to "GB", "uk" to "GB", "انگلستان" to "GB",
            "united states" to "US", "new york" to "US", "los angeles" to "US", "usa" to "US", "آمریکا" to "US",
            "france" to "FR", "paris" to "FR", "فرانسه" to "FR",
            "finland" to "FI", "helsinki" to "FI", "فنلاند" to "FI",
            "sweden" to "SE", "stockholm" to "SE", "سوئد" to "SE",
            "switzerland" to "CH", "zurich" to "CH", "سوئیس" to "CH",
            "turkey" to "TR", "istanbul" to "TR", "ترکیه" to "TR",
            "singapore" to "SG", "سنگاپور" to "SG",
            "japan" to "JP", "tokyo" to "JP", "ژاپن" to "JP",
            "canada" to "CA", "toronto" to "CA", "کانادا" to "CA",
            "poland" to "PL", "warsaw" to "PL", "لهستان" to "PL",
            "austria" to "AT", "vienna" to "AT", "اتریش" to "AT",
            "uae" to "AE", "dubai" to "AE", "امارات" to "AE"
        )
        return mapping.firstOrNull { (key, _) -> normalized.contains(key) }?.second
    }
}
