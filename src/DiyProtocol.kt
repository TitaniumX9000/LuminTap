package net.stellafield.lumintap

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Private v2 wire format. This is independent of the physical card protocols. */
object DiyProtocol {
    private const val VERSION: Byte = 2
    private const val IV_SIZE = 12
    private const val TAG_SIZE = 16
    private val aid = Type4.hex("F05441504C414254")
    private val random = SecureRandom()

    private fun challenge() = ByteArray(16).also(random::nextBytes)

    private fun sw(status: Int) = byteArrayOf((status ushr 8).toByte(), status.toByte())

    // Keep authentication and encryption keys separate. This lab protocol expects a
    // high-entropy shared secret, not a user password or a hardware-backed key.
    private class Keys(secret: String) {
        private fun derive(purpose: String, secret: String) =
            MessageDigest.getInstance("SHA-256")
                .digest(
                    ("LuminTapDIYToolbox-v2:" + purpose + ":" + secret).toByteArray(Charsets.UTF_8)
                )

        private val encryption = SecretKeySpec(derive("enc", secret), "AES")
        private val authentication = SecretKeySpec(derive("auth", secret), "HmacSHA256")

        private fun context(nonce: ByteArray, sector: Int) =
            byteArrayOf(VERSION, sector.toByte()) + nonce

        fun proof(nonce: ByteArray, sector: Int): ByteArray =
            Mac.getInstance("HmacSHA256").run {
                init(authentication)
                doFinal(context(nonce, sector)).copyOf(TAG_SIZE)
            }

        fun seal(nonce: ByteArray, sector: Int, plain: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = ByteArray(IV_SIZE).also(random::nextBytes)
            cipher.init(Cipher.ENCRYPT_MODE, encryption, GCMParameterSpec(TAG_SIZE * 8, iv))
            cipher.updateAAD(context(nonce, sector))
            return iv + cipher.doFinal(plain)
        }

        fun open(nonce: ByteArray, sector: Int, frame: ByteArray): ByteArray {
            require(frame.size >= IV_SIZE + TAG_SIZE)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                encryption,
                GCMParameterSpec(TAG_SIZE * 8, frame, 0, IV_SIZE),
            )
            cipher.updateAAD(context(nonce, sector))
            return cipher.doFinal(frame, IV_SIZE, frame.size - IV_SIZE)
        }
    }

    private class Sector(val keys: Keys, value: String) {
        val data =
            if (ToolboxFiles.binary(value)) Type4.hex(value.substring(ToolboxFiles.PREFIX.length))
            else value.toByteArray().let { if (it.size > 160) it.copyOf(160) else it }
    }

    fun preview(secret: String, value: String, index: Int): String {
        val s = Sector(Keys(secret), value)
        return ToolboxProtocols.hex(s.keys.seal(challenge(), index, s.data))
    }

    private class Session(val sector: (Int) -> Sector) {
        private var selected = false
        private var pending: ByteArray? = null
        private var verified: ByteArray? = null
        private var authenticated = -1

        private fun invalidate() {
            pending = null
            verified = null
            authenticated = -1
        }

        fun reset() {
            selected = false
            invalidate()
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
                    invalidate()
                    if (command.size != 5 || command[4].toInt() != 16) return sw(0x6700)
                    val fresh = challenge()
                    pending = fresh
                    fresh + sw(0x9000)
                }
                0x20 -> {
                    val nonce = pending
                    invalidate()
                    if (command.size != 21 || command[4].toInt() != 16) return sw(0x6700)
                    if (
                        nonce == null ||
                            p2 !in 0..15 ||
                            !MessageDigest.isEqual(
                                sector(p2).keys.proof(nonce, p2),
                                command.copyOfRange(5, 21),
                            )
                    )
                        return sw(0x6300)
                    authenticated = p2
                    verified = nonce
                    sw(0x9000)
                }
                0xb0 -> {
                    val nonce = verified ?: return sw(0x6982)
                    if (p1 != authenticated) return sw(0x6982)
                    val s = sector(p1)
                    s.keys.seal(nonce, p1, s.data) + sw(0x9000)
                }
                0xca -> {
                    val i = maxOf(0, authenticated)
                    byteArrayOf(
                        VERSION,
                        i.toByte(),
                        if (authenticated >= 0) 1 else 0,
                        (sector(i).data.size + IV_SIZE + TAG_SIZE).toByte(),
                        0x90.toByte(),
                        0,
                    )
                }
                else -> sw(0x6d00)
            }
        }
    }

    private var live: Session? = null

    @Synchronized
    fun configure(keys: Array<String>, values: Array<String>): Boolean {
        if (keys.size != 16 || values.size != 16) return false
        // Prepare every sector before live HCE; never derive keys on a reader callback.
        val cache = HashMap<String, Keys>()
        val sectors =
            Array(16) { i -> Sector(cache.getOrPut(keys[i]) { Keys(keys[i]) }, values[i]) }
        live = Session(sectors::get)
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
    ): String {
        val simulationSector = Sector(Keys(keys[sector]), values[sector])
        val card = Session { index ->
            check(index == sector)
            simulationSector
        }
        val number = sector.toString().padStart(2, '0')
        val key = Keys(reader)
        val select = card.exchange(Type4.hex("00A4040008") + aid)
        val nonce = card.exchange(Type4.hex("0084000010")).copyOf(16)
        val tag = key.proof(nonce, sector)
        val result = card.exchange(byteArrayOf(0, 32, 0, sector.toByte(), 16) + tag)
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
            if (
                ok &&
                    read.size >= IV_SIZE + TAG_SIZE + 2 &&
                    read.takeLast(2) == listOf(0x90.toByte(), 0.toByte())
            ) {
                val cipher = read.copyOf(read.size - 2)
                val plain = key.open(nonce, sector, cipher)
                appendLine("C ← ${hex(cipher)} 9000")
                if (ToolboxFiles.binary(values[sector])) append("DECRYPTED HEX: ${hex(plain)}")
                else append("✓ DECRYPTED: ${String(plain,Charsets.UTF_8)}")
            } else append("C ← ${hex(read)} (DENIED)")
        }
    }
}
