package net.stellafield.lumintap

import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.*
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import net.stellafield.lumintap.ToolboxProtocols.apdu
import net.stellafield.lumintap.ToolboxProtocols.cmac
import net.stellafield.lumintap.ToolboxProtocols.hex
import net.stellafield.lumintap.ToolboxProtocols.join
import net.stellafield.lumintap.ToolboxProtocols.mac8
import net.stellafield.lumintap.ToolboxProtocols.status

object ApduLab {
    const val SAMPLE_AID: String = "F04C554D494E01"
    const val READ: String = "80CA000000"
    const val SAMPLE_RULE: String = READ + " => 4C756D696E5461709000"
    const val CHALLENGE: String = "0084000010"
    const val AUTH: String = "0082000008"
    const val SAMPLE_AUTH: String = CHALLENGE + "\n" + AUTH + "{MAC}\n" + READ
    private val RNG: SecureRandom = SecureRandom()

    @JvmStatic
    fun aid(value: String): String {
        val bytes = hex(value)
        if (bytes.size < 5 || bytes.size > 16)
            throw IllegalArgumentException("AID: 5\u201316 bytes")
        return hex(bytes)
    }

    @JvmStatic
    fun command(value: String): ByteArray {
        val c = hex(value)
        val n = c.size
        if (n == 4 || n == 5) return c
        if (n > 5 && c[4].toInt() != 0) {
            val end = 5 + ((c[4].toInt() and 255))
            if (n == end || n == end + 1) return c
        } else if (n >= 7) {
            val lc = ((c[5].toInt() and 255)) * 256 + ((c[6].toInt() and 255))
            if (n == 7 || (lc > 0 && (n == 7 + lc || n == 9 + lc))) return c
        }
        throw IllegalArgumentException("Invalid APDU length (Lc / Le)")
    }

    @JvmStatic
    fun response(text: String): ByteArray {
        val r = hex(text)
        if (r.size < 2 || r.size > 258)
            throw IllegalArgumentException("Response: 0\u2013256 bytes + SW1 SW2")
        return r
    }

    @JvmStatic
    fun mac(algorithm: Int, key: ByteArray, challenge: ByteArray): ByteArray {
        if (algorithm == 0) return mac8(cmac(key, challenge))
        if (algorithm != 1) throw IllegalArgumentException("Select a MAC algorithm")
        val hmac = Mac.getInstance("HmacSHA256")
        hmac.init(SecretKeySpec(key, "HmacSHA256"))
        return Arrays.copyOf(hmac.doFinal(challenge), 8)
    }

    fun interface Link {
        fun send(command: ByteArray): ByteArray
    }

    const val RAW: Int = 2

    @JvmStatic
    fun algorithmAt(index: Int): Int {
        return (if (index == 0) RAW else index - 1)
    }

    @JvmStatic
    fun validate(
        aidText: String,
        script: String,
        key: String,
        algorithm: Int,
    ): MutableList<String> {
        if (!aidText.trim().isEmpty()) aid(aidText)
        val lines: MutableList<String> = ArrayList()
        var hasChallenge = false
        for (rawLine in script.split(Regex("\\R")).toTypedArray()) {
            var line = rawLine
            line = line.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val original = line
            if ("=>" in line) {
                val expected = line.substringAfter("=>").trim()
                if (expected.startsWith("SW=", true)) {
                    require(hex(expected.substring(3)).size == 2) { "SW=9000" }
                } else response(expected)
                line = line.substringBefore("=>").trim()
            }
            if (line.contains("{MAC}")) {
                if (algorithm == RAW || !hasChallenge || hex(key).size == 0)
                    throw IllegalArgumentException("MAC needs an algorithm, key and GET CHALLENGE")
                if (algorithm == 0 && hex(key).size != 16)
                    throw IllegalArgumentException("AES-128 key: 16 bytes")
            }
            if (line.contains("{CHALLENGE}")) {
                if (!hasChallenge) throw IllegalArgumentException("GET CHALLENGE required")
            } else {
                val c = command(line.replace("{MAC}", "0000000000000000"))
                if (((c[1].toInt() and 255)) == 132) hasChallenge = true
            }
            lines.add(original)
        }
        if (aidText.trim().isEmpty() && lines.isEmpty())
            throw IllegalArgumentException("Enter AID or APDU")
        return lines
    }

    @JvmStatic
    fun run(
        link: Link,
        aidText: String,
        script: String,
        key: String,
        algorithm: Int,
        trace: StringBuilder,
    ) {
        val lines = validate(aidText, script, key, algorithm)
        if (!aidText.trim().isEmpty()) {
            val select = apdu(0, 164, 4, 0, hex(aid(aidText)))
            val result = exchange(link, select, trace)
            if (!lines.isEmpty()) status(result, 144, 0)
        }
        var challenge: ByteArray? = null
        for ((step, rawLine) in lines.withIndex()) {
            var line = rawLine.substringBefore("=>").trim()
            val proof = line.contains("{MAC}")
            if (proof || line.contains("{CHALLENGE}")) {
                if (challenge == null || challenge.size == 0) throw IOException("No challenge")
                line = line.replace("{CHALLENGE}", hex(challenge))
                if (proof) line = line.replace("{MAC}", hex(mac(algorithm, hex(key), challenge)))
            }
            val c = command(line)
            val r = exchange(link, c, trace)
            if ("=>" in rawLine) {
                val expected = rawLine.substringAfter("=>").trim()
                val ok = if (expected.startsWith("SW=", true))
                    r.copyOfRange(r.size - 2, r.size).contentEquals(hex(expected.substring(3)))
                else r.contentEquals(response(expected))
                if (!ok) throw IOException("ASSERT FAIL · step " + (step + 1))
                trace.append("ASSERT PASS · step ").append(step + 1).append('\n')
            }
            if (proof) status(r, 144, 0)
            if (
                ((c[1].toInt() and 255)) == 132 &&
                    (algorithm != RAW || script.contains("{CHALLENGE}"))
            ) {
                status(r, 144, 0)
                challenge = Arrays.copyOf(r, r.size - 2)
            }
        }
    }

    private fun exchange(link: Link, c: ByteArray, trace: StringBuilder): ByteArray {
        trace.append("\u2192 ").append(hex(c)).append('\n')
        val start = System.nanoTime()
        val r = link.send(c)
        val micros = (System.nanoTime() - start) / 1000
        trace.append("\u2190 ").append(hex(r)).append('\n')
        trace.append("RTT ").append(micros).append(" µs\n")
        if (r.size < 2) throw IOException("Missing SW1 SW2")
        return r
    }

    interface Responder {
        fun aid(): String

        fun reply(command: ByteArray?): ByteArray

        fun reset()

        fun summary(): String
    }

    class Rule {
        val from: String
        val to: String
        val beforeAuth: Boolean
        val result: ByteArray

        constructor(route: String, value: String) {
            var route = route
            beforeAuth = route.startsWith("?")
            if (beforeAuth) route = route.substring(1).trim()
            val states = route.split(Regex("->")).toTypedArray()
            from = states[0].trim()
            to = (if (states.size == 2) states[1].trim() else "")
            if (
                states.size > 2 ||
                    !((from == "*") || from.matches(Regex("[A-Za-z0-9_-]{1,32}"))) ||
                    (states.size == 2 && !to.matches(Regex("[A-Za-z0-9_-]{1,32}")))
            )
                throw IllegalArgumentException("state -> next")
            result = response(value)
        }
    }

    class Session : Responder {
        val aid: String
        private val selectResponse: ByteArray
        private val key: ByteArray
        private val algorithm: Int
        private var state: String = "start"
        private val replies: MutableMap<String, Rule> = LinkedHashMap()
        private var selected: Boolean = false
        private var verified: Boolean = false
        private var challenge: ByteArray? = null

        constructor(
            app: String,
            select: String,
            rules: String,
            algorithm: Int,
            secret: String,
        ) : this(app, select, rules, algorithm, secret, true)

        private constructor(
            app: String,
            select: String,
            rules: String,
            algorithm: Int,
            secret: String?,
            live: Boolean,
        ) {
            aid = ApduLab.aid(app)
            if (
                (aid == "D2760000850101") ||
                    (aid == "F05441504C414254") ||
                    (aid == "F05441504C414231")
            )
                throw IllegalArgumentException("AID already used by LuminTap")
            selectResponse = response(select)
            this.algorithm = algorithm
            key = (if (!live || algorithm == RAW) ByteArray(0) else hex(requireNotNull(secret)))
            if (live && ((algorithm == 0 && key.size != 16) || (algorithm == 1 && key.size < 16)))
                throw IllegalArgumentException("AES: 16 bytes \u00b7 HMAC: \u226516 bytes")
            var number = 0
            for (rawLine in rules.split(Regex("\\R")).toTypedArray()) {
                number++
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                try {
                    val parts = line.split(Regex("=>")).toTypedArray()
                    if (parts.size != 2) throw IllegalArgumentException("C-APDU => R-APDU")
                    val bar = parts[0].indexOf('|')
                    val rule =
                        Rule((if (bar < 0) "*" else parts[0].substring(0, bar).trim()), parts[1])
                    val match = hex(command(parts[0].substring(bar + 1)))
                    if (
                        match.startsWith("00A404") ||
                            (algorithm != RAW &&
                                (match.startsWith("0084") || match.startsWith("0082")))
                    )
                        throw IllegalArgumentException("Reserved command")
                    if (replies.put(rule.from + ":" + match, rule) != null)
                        throw IllegalArgumentException("Duplicate command")
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("#" + number + " \u00b7 " + e.message)
                }
            }
        }

        override fun aid(): String {
            return aid
        }

        override fun summary(): String {
            return state +
                ((if (algorithm == RAW) ""
                else (if (verified) " \u00b7 \u2713" else " \u00b7 \ud83d\udd12")))
        }

        override fun reset() {
            state = "start"
            selected = false
            verified = false
            challenge = null
        }

        override fun reply(c: ByteArray?): ByteArray {
            if (c == null || c.size < 4) return hex("6700")
            if (c[0].toInt() == 0 && c[1] == 164.toByte() && c[2].toInt() == 4) {
                reset()
                val end = 5 + aid.length / 2
                if (
                    (c.size != end && c.size != end + 1) ||
                        c[4].toInt() != end - 5 ||
                        !(aid == hex(Arrays.copyOfRange(c, 5, end)))
                )
                    return hex("6A82")
                selected =
                    selectResponse[selectResponse.size - 2] == 144.toByte() &&
                        selectResponse[selectResponse.size - 1].toInt() == 0
                return selectResponse.clone()
            }
            if (!selected) return hex("6999")
            val cmd = hex(c)
            if (algorithm != RAW) {
                if (cmd.startsWith("0084")) {
                    verified = false
                    challenge = null
                    if (!(cmd == CHALLENGE)) return hex("6C10")
                    val fresh = ByteArray(16)
                    RNG.nextBytes(fresh)
                    challenge = fresh
                    return join(fresh, hex("9000"))
                }
                if (cmd.startsWith("0082")) {
                    val pending: ByteArray? = challenge
                    verified = false
                    challenge = null
                    if (pending == null) return hex("6985")
                    if (c.size != 13 || !cmd.startsWith(AUTH)) return hex("6700")
                    try {
                        verified =
                            MessageDigest.isEqual(
                                mac(algorithm, key, pending),
                                Arrays.copyOfRange(c, 5, 13),
                            )
                    } catch (invalidKey: Exception) {
                        return hex("6F00")
                    }
                    return hex((if (verified) "9000" else "6982"))
                }
            }
            var rule: Rule? = replies.get(state + ":" + cmd)
            if (rule == null) rule = replies.get("*:" + cmd)
            if (algorithm != RAW && !verified && (rule == null || !rule.beforeAuth))
                return hex("6982")
            if (rule == null) return hex("6D00")
            if (!rule.to.isEmpty()) state = rule.to
            return rule.result.clone()
        }

        companion object {
            @JvmStatic
            fun validateProfile(
                app: String,
                select: String,
                rules: String,
                algorithm: Int,
            ): Session {
                return Session(app, select, rules, algorithm, null, false)
            }
        }
    }
}
