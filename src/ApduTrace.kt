package net.stellafield.lumintap

import net.stellafield.lumintap.ToolboxProtocols.hex

class ApduTrace {
    private val lines: java.util.ArrayDeque<String> = java.util.ArrayDeque()
    private var length: Int = 0
    private var truncated: Boolean = false

    fun clear() {
        lines.clear()
        length = 0
        truncated = false
    }

    fun empty(): Boolean {
        return lines.isEmpty()
    }

    fun add(text: String) {
        for (line in text.split(Regex("\\R")).toTypedArray()) {
            if (line.isEmpty()) continue
            var detail = ""
            try {
                if (line.startsWith("\u2192 ")) detail = header(hex(line.substring(2)))
                else if (line.startsWith("\u2190 ")) {
                    val bytes = hex(line.substring(2))
                    detail = status(bytes)
                    if (bytes.size in 3..4098)
                        detail += "\n" + Studio.inspect(bytes.copyOf(bytes.size - 2))
                }
            } catch (malformed: IllegalArgumentException) {
                detail = "Invalid hex"
            }
            var item = line + "\n" + ((if (detail.isEmpty()) "" else detail + "\n\n"))
            if (item.length > LIMIT) {
                item = item.substring(0, LIMIT - 3) + "\u2026\n"
                truncated = true
            }
            lines.add(item)
            length += item.length
            while (length > LIMIT) {
                length -= lines.removeFirst().length
                truncated = true
            }
        }
    }

    fun text(): String {
        return ((if (truncated) "\u2026\n" else "")) + lines.joinToString("")
    }

    companion object {
        @JvmStatic fun replay(text: String, local: ApduLab.Responder): String {
            require(text.length in 1..LIMIT)
            val out = StringBuilder()
            var pending: String? = null
            var step = 0
            var failed = 0
            local.reset()
            for (line in text.lineSequence().map { it.trim() }) {
                when {
                    line.startsWith("→") -> {
                        require(pending == null && ++step <= 256)
                        pending = hex(local.reply(ApduLab.command(line.drop(1).trim())))
                        out.appendLine(line).appendLine("← $pending")
                    }
                    line.startsWith("←") -> {
                        val expected = hex(ApduLab.response(line.drop(1).trim()))
                        require(pending != null)
                        if (pending != expected) {
                            failed++
                            out.appendLine("≠ #$step · $expected")
                        }
                        pending = null
                    }
                }
                require(out.length <= LIMIT)
            }
            require(step > 0 && pending == null)
            return "✓ " + (step-failed) + "/$step · ≠ $failed\n$out"
        }

        private const val LIMIT: Int = 65536

        @JvmStatic
        fun header(c: ByteArray): String {
            if (c.size < 4) return "Invalid header"
            val h = hex(java.util.Arrays.copyOf(c, 4))
            var fields =
                "CLA " +
                    h.substring(0, 2) +
                    "  INS " +
                    h.substring(2, 4) +
                    "  P1 " +
                    h.substring(4, 6) +
                    "  P2 " +
                    h.substring(6)
            val n = c.size
            if (n == 4) return fields
            val extended = n > 5 && c[4].toInt() == 0
            val offset = (if (extended) 7 else 5)
            if (n < offset) return fields + " \u00b7 invalid length"
            val size = (if (extended) word(c, 5) else (c[4].toInt() and 255))
            if (n == offset) return fields + "\nLe " + le(size, extended)
            val left = n - offset - size
            if (size == 0 || (left != 0 && left != ((if (extended) 2 else 1))))
                return fields + " \u00b7 invalid length"
            fields += "\nLc " + size
            if (left != 0)
                fields +=
                    "  Le " +
                        le((if (extended) word(c, n - 2) else (c[n - 1].toInt() and 255)), extended)
            return fields
        }

        private fun word(data: ByteArray, i: Int): Int {
            return ((data[i].toInt() and 255)) * 256 + ((data[i + 1].toInt() and 255))
        }

        private fun le(value: Int, extended: Boolean): Int {
            return (if (value != 0) value else (if (extended) 65536 else 256))
        }

        @JvmStatic
        fun status(r: ByteArray): String {
            if (r.size < 2) return "Missing SW1 SW2"
            val sw = word(r, r.size - 2)
            val code = hex(java.util.Arrays.copyOfRange(r, r.size - 2, r.size))
            var detail: String
            when (sw) {
                36864 -> {
                    detail = "OK"
                }
                26368 -> {
                    detail = "Wrong length"
                }
                27010 -> {
                    detail = "Security status not satisfied"
                }
                27013 -> {
                    detail = "Conditions not satisfied"
                }
                27266 -> {
                    detail = "File or application not found"
                }
                27904 -> {
                    detail = "Unknown instruction"
                }
                28160 -> {
                    detail = "Unknown class"
                }
                else -> {
                    detail =
                        (if (((sw shr 8)) == 97) "More data"
                        else (if (((sw shr 8)) == 108) "Wrong Le" else ""))
                }
            }
            return "SW1 " +
                code.substring(0, 2) +
                "  SW2 " +
                code.substring(2) +
                "  \u00b7  " +
                (r.size - 2) +
                " B" +
                ((if (detail.isEmpty()) "" else "  \u00b7  " + detail))
        }
    }
}
