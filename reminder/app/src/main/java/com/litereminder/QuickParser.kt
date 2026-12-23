package com.litereminder

import java.time.LocalDateTime

/** Quick Remind: memahami kalimat Indonesia/Inggris secara offline. */
object QuickParser {
    data class Result(val title: String, val time: LocalDateTime?, val every: Int)
    private const val UNIT = "(menit|mnt|minutes?|mins?|jam|hours?|hrs?|hari|days?)"
    private val relative = Regex("\\b(?:(?:in|dalam)\\s+(\\d{1,4})\\s*$UNIT|(\\d{1,4})\\s*$UNIT\\s+lagi)\\b")
    private val clock = Regex("\\b(?:(?:jam|pukul|at)\\s*(\\d{1,2})(?:[:.](\\d{2}))?|(\\d{1,2}):(\\d{2}))(?:\\s*(pagi|siang|sore|malam|am|pm))?\\b")
    private val daily = Regex("\\b(setiap hari|tiap hari|every day|daily)\\b")
    private val weekly = Regex("\\b(setiap minggu|tiap minggu|every week|weekly)\\b")
    private val day = Regex("\\b(besok|tomorrow|lusa)\\b")

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        var rest = input
        fun take(r: Regex): MatchResult? = r.find(rest.lowercase())?.also { rest = rest.removeRange(it.range) }
        val every = if (take(daily) != null) 1 else if (take(weekly) != null) 7 else 0
        var time: LocalDateTime? = null
        val rel = take(relative)
        if (rel != null) {
            val g = rel.groupValues
            val n = g[1].ifEmpty { g[3] }.toLong()
            val u = g[2].ifEmpty { g[4] }
            time = when {
                u.startsWith("m") -> now.plusMinutes(n)
                u == "jam" || u.startsWith("h") && u != "hari" -> now.plusHours(n)
                else -> now.plusDays(n)
            }
        } else {
            val d = take(day)?.value
            val add = when (d) { "lusa" -> 2L; null -> 0L; else -> 1L }
            val m = take(clock)?.groupValues
            var h = m?.let { it[1].ifEmpty { it[3] }.toInt() } ?: if (d != null) 9 else -1
            val min = m?.let { it[2].ifEmpty { it[4] }.ifEmpty { "0" }.toInt() } ?: 0
            when (m?.get(5)) {
                "pagi", "am" -> if (h == 12) h = 0
                "siang" -> if (h < 11) h += 12
                "sore", "pm" -> if (h < 12) h += 12
                "malam" -> if (h == 12) h = 0 else if (h < 12) h += 12
            }
            if (h in 0..23 && min in 0..59) {
                var t = now.toLocalDate().plusDays(add).atTime(h, min)
                if (!t.isAfter(now)) t = t.plusDays(1)
                time = t
            }
        }
        return Result(rest.replace(Regex("\\s+"), " ").trim().ifEmpty { input.trim() }, time, every)
    }
}
