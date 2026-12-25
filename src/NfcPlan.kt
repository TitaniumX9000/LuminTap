package net.stellafield.lumintap

import java.time.ZonedDateTime
import java.util.BitSet

class NfcPlan(input: List<Window>) {
    // ISO weekdays. An overnight interval belongs to the day it starts.
    data class Window @JvmOverloads constructor(val off: Int, val on: Int, val days: Int = ALL) {
        init {
            require(off in 0 until DAY && on in 0 until DAY && off != on && days in 1..ALL)
        }

        fun contains(time: ZonedDateTime): Boolean {
            val minute = time.hour * 60 + time.minute
            val today = time.dayOfWeek.value - 1
            val day = if (off > on && minute < on) (today + 6) % 7 else today
            return days and (1 shl day) != 0 &&
                (if (off < on) minute in off until on else minute >= off || minute < on)
        }

        fun encode() = "$off,$on" + if (days == ALL) "" else ",$days"
    }

    val windows = input.toMutableList()
    private val quiet = BitSet(WEEK)

    init {
        for (w in windows) for (day in 0..6) {
            if (w.days and (1 shl day) == 0) continue
            val start = day * DAY + w.off
            val end = day * DAY + w.on + if (w.off > w.on) DAY else 0
            quiet.set(start, minOf(end, WEEK))
            if (end > WEEK) quiet.set(0, end - WEEK)
        }
    }

    fun conflicts(index: Int): Boolean =
        conflict(windows[index], index) >= 0

    fun conflict(candidate: Window, skip: Int): Int {
        val bits = NfcPlan(listOf(candidate)).quiet
        return windows.indices.firstOrNull {
            it != skip && bits.intersects(NfcPlan(listOf(windows[it])).quiet)
        } ?: -1
    }

    fun usable() = !quiet.isEmpty && quiet.cardinality() < WEEK

    fun offAt(time: ZonedDateTime) =
        quiet[(time.dayOfWeek.value - 1) * DAY + time.hour * 60 + time.minute]

    fun resumeAt(now: ZonedDateTime, enabled: Boolean, bypass: Boolean): ZonedDateTime? =
        if (enabled && !bypass && offAt(now)) next(now) else null

    fun next(now: ZonedDateTime): ZonedDateTime? {
        if (!usable()) return null
        val off = offAt(now)
        var t = now.withSecond(0).withNano(0)
        // A spring-forward gap can skip the only short window in a week.
        repeat(15 * DAY) {
            t = t.plusMinutes(1)
            if (offAt(t) != off) return t
        }
        return null
    }

    fun encode() = windows.joinToString("") { it.encode() + ";" }

    companion object {
        const val DAY = 1440
        const val ALL = 127
        private const val WEEK = 7 * DAY

        fun parse(row: String): Window? {
            val parts = row.split(',')
            if (parts.size !in 2..3) return null
            return try {
                Window(parts[0].toInt(), parts[1].toInt(), parts.getOrNull(2)?.toInt() ?: ALL)
            } catch (_: IllegalArgumentException) { null }
        }

        @JvmStatic fun decode(value: String?, oldOff: Int, oldOn: Int) =
            NfcPlan((value ?: "$oldOff,$oldOn").split(';').mapNotNull(::parse))
    }
}

internal data class CardRule(val window: NfcPlan.Window, val id: String, val warm: Boolean = false) {
    fun encode() = (if (warm) "w" else "") + window.encode() + ":" + id

    companion object {
        fun decode(value: String) = value.lines().mapNotNull { row ->
            val id = row.substringAfter(':', "")
            val window = NfcPlan.parse(row.substringBefore(':').removePrefix("w"))
            if (window == null || id.isBlank()) null else CardRule(window, id, row.startsWith("w"))
        }

        // Adjacent windows can switch cards without a gap. Walk real minutes across DST.
        fun nextChange(rules: List<CardRule>, now: ZonedDateTime): ZonedDateTime? {
            val warm = rules.filter { it.warm }
            if (warm.isEmpty()) return null
            fun match(t: ZonedDateTime) = warm.firstOrNull { it.window.contains(t) }
            val current = match(now)
            var t = now.withSecond(0).withNano(0)
            repeat(15 * NfcPlan.DAY) {
                t = t.plusMinutes(1)
                if (match(t) != current) return t
            }
            return null
        }

        // First matching, still-existing card wins. Never rewrite the fallback.
        fun choose(rules: List<CardRule>, now: ZonedDateTime, valid: (String) -> Boolean) =
            rules.firstOrNull { it.window.contains(now) && valid(it.id) }?.id
    }
}
