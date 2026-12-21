package net.stellafield.lumintap

import java.io.*
import java.nio.charset.StandardCharsets

object ToolboxFiles {
    const val PREFIX: String = "lt:block64:"

    @JvmStatic
    fun read(input: InputStream, binary: Boolean): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (true) {
            val n = input.read(chunk)
            if (n == -1) break
            if (buffer.size() + n > 65536) throw IOException()
            buffer.write(chunk, 0, n)
        }
        val bytes = buffer.toByteArray()
        if (binary) {
            if (bytes.size != 1024) throw IOException()
            return bytes
        }
        var text = String(bytes, StandardCharsets.UTF_8).replaceFirst(Regex("^\ufeff"), "")
        if (text.contains("+")) {
            val blocks = StringBuilder()
            var sector = 0
            for (rawLine in text.split(Regex("\\R")).toTypedArray()) {
                var line = rawLine
                line = line.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("+")) {
                    if (
                        !line.equals("+Sector " + sector, ignoreCase = true) ||
                            blocks.length != sector * 128
                    )
                        throw IOException()
                    sector++
                } else {
                    if (sector == 0 || !line.matches(Regex("[0-9a-fA-F]{32}"))) throw IOException()
                    blocks.append(line)
                }
            }
            if (sector != 16) throw IOException()
            text = blocks.toString()
        }
        text = text.replace(Regex("[\\s:]"), "")
        if (!text.matches(Regex("[0-9A-Fa-f]{2048}"))) throw IOException()
        return ToolboxProtocols.hex(text)
    }

    @JvmStatic
    fun export(values: Array<String>, format: Int): ByteArray {
        if (values.size != 16 || format < 0 || format > 2) throw IllegalArgumentException()
        val result = StringBuilder()
        for (i in 0 until values.size) {
            val hex = sector(values[i])
            if (format == 2) result.append("+Sector ").append(i).append('\n')
            for (j in 0 until 128 step 32) {
                result.append(hex, j, j + 32)
                if (format != 0) result.append('\n')
            }
        }
        return (if (format == 0) ToolboxProtocols.hex(result.toString())
        else result.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    @JvmStatic
    fun binary(value: String): Boolean {
        return value.startsWith(PREFIX) &&
            value.length == PREFIX.length + 128 &&
            (PREFIX.length until value.length).all { value[it] in "0123456789abcdefABCDEF" }
    }

    @JvmStatic
    fun sector(value: String): String {
        if (binary(value)) return value.substring(PREFIX.length)
        val data = ByteArray(64)
        val text = value.toByteArray(StandardCharsets.UTF_8)
        if (text.size > 48) throw IllegalArgumentException()
        System.arraycopy(text, 0, data, 0, text.size)
        System.arraycopy(ToolboxProtocols.hex("FFFFFFFFFFFFFF078069FFFFFFFFFFFF"), 0, data, 48, 16)
        return ToolboxProtocols.hex(data)
    }

    @JvmStatic
    fun display(value: String): String {
        if (!binary(value)) return value
        val bytes = ToolboxProtocols.hex(sector(value).substring(0, 96))
        var end = bytes.size
        while (end > 0 && bytes[end - 1].toInt() == 0) end--
        val out = StringBuilder()
        var i = 0
        while (i < end) {
            val b = (bytes[i].toInt() and 255)
            val n = (if (b < 128) 1 else (if (b < 224) 2 else (if (b < 240) 3 else 4)))
            val ch = (if (i + n <= end) String(bytes, i, n, StandardCharsets.UTF_8) else "")
            if (b < 32 || b == 127 || ch.isEmpty() || ch.contains("\ufffd")) {
                out.append("\\x").append(ToolboxProtocols.hex(byteArrayOf(bytes[i++])))
            } else {
                if (b == '\\'.code) out.append('\\')
                out.append(ch)
                i += n
            }
        }
        return out.toString()
    }

    @JvmStatic
    fun fromText(prior: String, text: String): String {
        if (!binary(prior)) return text
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            if (
                text.startsWith("\\x", i) &&
                    i + 4 <= text.length &&
                    text.substring(i + 2, i + 4).matches(Regex("[0-9a-fA-F]{2}"))
            ) {
                out.write(Integer.parseInt(text.substring(i + 2, i + 4), 16))
                i += 4
            } else {
                if (text.startsWith("\\\\", i)) i++
                val next = i + Character.charCount(text.codePointAt(i))
                val chunk = text.substring(i, next).toByteArray(StandardCharsets.UTF_8)
                out.write(chunk, 0, chunk.size)
                i = next
            }
            if (out.size() > 48) throw IllegalArgumentException()
        }
        return PREFIX +
            ToolboxProtocols.hex(java.util.Arrays.copyOf(out.toByteArray(), 48)) +
            sector(prior).substring(96)
    }
}
