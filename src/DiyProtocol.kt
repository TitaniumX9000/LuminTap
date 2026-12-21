package net.stellafield.lumintap

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Private v1 wire format. This is independent of the physical card protocols. */
object DiyProtocol {
    // digest() resets the provider. Do not share its mutable state between UI and HCE.
    private val digests = ThreadLocal.withInitial { MessageDigest.getInstance("SHA-256") }

    private fun sha256() = requireNotNull(digests.get()).apply { reset() }

    private val random = SecureRandom()
    private val aid = Type4.hex("F05441504C414254")
    private val domain = "LuminTapDIYToolboxKey-v1:".toByteArray()

    private fun derive(secret: String): ByteArray =
        sha256().run {
            update(domain)
            digest(secret.toByteArray())
        }

    private fun auth(key: ByteArray, nonce: ByteArray, sector: Int): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            update(nonce)
            update(sector.toByte())
            doFinal().copyOf(8)
        }

    // The existing reader expects SHA-256(key || sector || big-endian counter).
    private fun transform(key: ByteArray, sector: Int, data: ByteArray): ByteArray {
        val out = data.clone()
        if (out.isEmpty()) return out
        val digest = sha256()
        val seed = ByteBuffer.allocate(37).put(key).put(sector.toByte())
        for (offset in out.indices step 32) {
            seed.putInt(33, offset / 32)
            val block = digest.digest(seed.array())
            for (i in 0 until minOf(32, out.size - offset)) {
                out[offset + i] = (out[offset + i].toInt() xor block[i].toInt()).toByte()
            }
        }
        return out
    }

    private class Sector(val key: ByteArray, index: Int, value: String) {
        val encrypted: ByteArray

        init {
            val raw =
                if (ToolboxFiles.binary(value))
                    Type4.hex(value.substring(ToolboxFiles.PREFIX.length))
                else value.toByteArray()
            encrypted = transform(key, index, if (raw.size > 160) raw.copyOf(160) else raw)
        }
    }

    fun preview(secret: String, value: String, index: Int) =
        ToolboxProtocols.hex(Sector(derive(secret), index, value).encrypted)

    private class Session(val sector: (Int) -> Sector, val challenge: () -> ByteArray) {
        private var selected = false
        private var nonce: ByteArray? = null
        private var authenticated = -1

        fun reset() {
            selected = false
            nonce = null
            authenticated = -1
        }

        fun exchange(command: ByteArray): ByteArray {
            if (command.size < 4) return sw(0x6700)
            if (command[0].toInt() != 0) return sw(0x6e00)
            val ins = command[1].toInt() and 255
            val p1 = command[2].toInt() and 255
            val p2 = command[3].toInt() and 255
            if (ins == 0xa4 && p1 == 4) {
                reset()
                selected =
                    command.size in 13..14 &&
                        command[4].toInt() == 8 &&
                        command.copyOfRange(5, 13).contentEquals(aid)
                return sw(if (selected) 0x9000 else 0x6a82)
            }
            if (!selected) return sw(0x6985)
            return when (ins) {
                0x84 -> {
                    authenticated = -1
                    val fresh = challenge()
                    nonce = fresh
                    fresh + sw(0x9000)
                }
                0x20 -> {
                    authenticated = -1
                    if (command.size != 13 || command[4].toInt() != 8) return sw(0x6700)
                    val pending = nonce ?: return sw(0x6300)
                    nonce = null
                    if (
                        p2 !in 0..15 ||
                            !MessageDigest.isEqual(
                                auth(sector(p2).key, pending, p2),
                                command.copyOfRange(5, 13),
                            )
                    )
                        return sw(0x6300)
                    authenticated = p2
                    sw(0x9000)
                }
                0xb0 -> if (authenticated == p1) sector(p1).encrypted + sw(0x9000) else sw(0x6982)
                0xca -> {
                    val i = maxOf(0, authenticated)
                    byteArrayOf(
                        1,
                        i.toByte(),
                        if (authenticated >= 0) 1 else 0,
                        sector(i).encrypted.size.toByte(),
                        0x90.toByte(),
                        0,
                    )
                }
                else -> sw(0x6d00)
            }
        }
    }

    private fun sw(status: Int) = byteArrayOf((status ushr 8).toByte(), status.toByte())

    private var live: Session? = null

    @Synchronized
    fun configure(keys: Array<String>, values: Array<String>): Boolean {
        if (keys.size != 16 || values.size != 16) return false
        // Prepare every sector before live HCE; never derive keys on a reader callback.
        val cache = HashMap<String, ByteArray>()
        val sectors =
            Array(16) { i -> Sector(cache.getOrPut(keys[i]) { derive(keys[i]) }, i, values[i]) }
        live = Session(sectors::get) { ByteArray(8).also(random::nextBytes) }
        return true
    }

    @Synchronized
    fun reset() {
        live?.reset()
    }

    @Synchronized fun exchange(command: ByteArray) = live?.exchange(command) ?: sw(0x6a82)

    fun virtualTap(
        keys: Array<String>,
        values: Array<String>,
        reader: String,
        sector: Int,
        seed: Long,
    ): String {
        // Only the simulator uses a deterministic challenge, for repeatable traces.
        val simulationSector = Sector(derive(keys[sector]), sector, values[sector])
        val card =
            Session({ index ->
                check(index == sector)
                simulationSector
            }) {
                sha256().digest(ByteBuffer.allocate(16).putLong(seed).putLong(2L).array()).copyOf(8)
            }
        val number = sector.toString().padStart(2, '0')
        val key = derive(reader)
        val select = card.exchange(Type4.hex("00A4040008") + aid)
        val nonce = card.exchange(Type4.hex("0084000008")).copyOf(8)
        val tag = auth(key, nonce, sector)
        val result = card.exchange(byteArrayOf(0, 32, 0, sector.toByte(), 8) + tag)
        val ok = result.contentEquals(sw(0x9000))
        val read = card.exchange(byteArrayOf(0, 0xb0.toByte(), sector.toByte(), 0, 0))
        fun hex(b: ByteArray) = ToolboxProtocols.hex(b)
        return buildString {
            appendLine("R → SELECT AID ${hex(aid)}")
            appendLine("C ← ${hex(select)}")
            appendLine("R → GET CHALLENGE")
            appendLine("C ← ${hex(nonce)} 9000")
            appendLine("R → AUTH S$number ${hex(tag)}")
            appendLine("C ← ${hex(result)} (${if(ok) "OK" else "AUTH FAIL"})")
            appendLine("R → READ S$number")
            if (ok) {
                val cipher = read.copyOf(read.size - 2)
                val plain = transform(key, sector, cipher)
                appendLine("C ← ${hex(cipher)} 9000")
                if (ToolboxFiles.binary(values[sector])) append("DECRYPTED HEX: ${hex(plain)}")
                else append("✓ DECRYPTED: ${String(plain,Charsets.UTF_8)}")
            } else append("C ← ${hex(read)} (DENIED)")
        }
    }
}
