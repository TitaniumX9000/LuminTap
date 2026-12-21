package net.stellafield.lumintap

import java.time.ZonedDateTime
import java.util.ArrayList
import java.util.BitSet

class NfcPlan {
    class Window {
        val off: Int
        val on: Int

        constructor(off: Int, on: Int) {
            if (off < 0 || off >= DAY || on < 0 || on >= DAY || on == off)
                throw IllegalArgumentException("Invalid NFC window")
            this.off = off
            this.on = on
        }
    }

    val windows: MutableList<Window>
    private val quiet: BitSet = BitSet(DAY)

    constructor(windows: MutableList<Window>) {
        this.windows = ArrayList(windows)
        for (w in windows) {
            if (w.off < w.on) quiet.set(w.off, w.on)
            else {
                quiet.set(w.off, DAY)
                quiet.set(0, w.on)
            }
        }
    }

    fun usable(): Boolean {
        return !quiet.isEmpty() && quiet.cardinality() < DAY
    }

    fun offAt(time: ZonedDateTime): Boolean {
        return quiet.get(time.getHour() * 60 + time.getMinute())
    }

    fun next(now: ZonedDateTime): ZonedDateTime? {
        if (!usable()) return null
        val off = offAt(now)
        var t = now.withSecond(0).withNano(0)
        for (i in 0 until 3 * DAY) {
            t = t.plusMinutes(1)
            if (offAt(t) != off) return t
        }
        return null
    }

    fun encode(): String {
        val out = StringBuilder()
        for (w in windows) out.append(w.off).append(',').append(w.on).append(';')
        return out.toString()
    }

    companion object {
        const val DAY: Int = 1440

        @JvmStatic
        fun decode(value: String?, oldOff: Int, oldOn: Int): NfcPlan {
            var value = value
            val windows: MutableList<Window> = ArrayList()
            if (value == null) value = oldOff.toString() + "," + oldOn
            for (row in value.split(Regex(";")).toTypedArray()) {
                val times = row.split(Regex(",")).toTypedArray()
                if (times.size != 2) continue
                try {
                    windows.add(Window(Integer.parseInt(times[0]), Integer.parseInt(times[1])))
                } catch (ignored: IllegalArgumentException) {}
            }
            return NfcPlan(windows)
        }
    }
}
