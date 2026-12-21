package net.stellafield.lumintap

import android.nfc.tech.IsoDep
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object ToolboxProtocols {
    @JvmStatic
    fun hex(text: String): ByteArray {
        val clean = text.replace(Regex("[\\s:]"), "")
        if (((clean.length and 1)) != 0 || !clean.matches(Regex("[0-9a-fA-F]*")))
            throw IllegalArgumentException("Expected even-length hexadecimal bytes")
        val out = ByteArray(clean.length / 2)
        for (i in 0 until out.size) out[i] =
            Integer.parseInt(clean.substring(2 * i, 2 * i + 2), 16).toByte()
        return out
    }

    @JvmStatic
    fun hex(data: ByteArray): String {
        val chars = "0123456789ABCDEF".toCharArray()
        val out = StringBuilder(data.size * 2)
        for (b in data) {
            out.append(chars[(((b.toInt() ushr 4)) and 15)])
            out.append(chars[(b.toInt() and 15)])
        }
        return out.toString()
    }

    @JvmStatic
    fun join(vararg pieces: ByteArray): ByteArray {
        var length = 0
        for (piece in pieces) length += piece.size
        val out = ByteArray(length)
        var at = 0
        for (piece in pieces) {
            System.arraycopy(piece, 0, out, at, piece.size)
            at += piece.size
        }
        return out
    }

    @JvmStatic
    fun apdu(cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray): ByteArray {
        if (data.size > 255)
            throw IllegalArgumentException("Short APDU supports at most 255 data bytes")
        return join(
            byteArrayOf(cla.toByte(), ins.toByte(), p1.toByte(), p2.toByte(), data.size.toByte()),
            data,
            byteArrayOf(0),
        )
    }

    @JvmStatic
    fun send(iso: IsoDep, command: ByteArray, trace: StringBuilder): ByteArray {
        val result = iso.transceive(command)
        trace.append("\u2192 ").append(hex(command)).append('\n')
        trace.append("\u2190 ").append(hex(result)).append('\n')
        return result
    }

    @JvmStatic
    fun status(response: ByteArray, sw1: Int, sw2: Int) {
        if (
            response.size < 2 ||
                ((response[response.size - 2].toInt() and 255)) != sw1 ||
                ((response[response.size - 1].toInt() and 255)) != sw2
        )
            throw IOException("Unexpected card status: " + hex(response))
    }

    @JvmStatic
    fun aesCbc(key: ByteArray, iv: ByteArray, data: ByteArray, decrypt: Boolean): ByteArray {
        if (key.size != 16 || iv.size != 16 || data.size % 16 != 0)
            throw IllegalArgumentException("AES-128 CBC needs 16-byte key, IV and complete blocks")
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(
            (if (decrypt) Cipher.DECRYPT_MODE else Cipher.ENCRYPT_MODE),
            SecretKeySpec(key, "AES"),
            IvParameterSpec(iv),
        )
        return cipher.doFinal(data)
    }

    @JvmStatic
    fun cmac(key: ByteArray, data: ByteArray): ByteArray {
        if (key.size != 16) throw IllegalArgumentException("AES-128 key must be 16 bytes")
        val aes = Cipher.getInstance("AES/ECB/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val l = aes.doFinal(ByteArray(16))
        val k1 = doubleBlock(l)
        val k2 = doubleBlock(k1)
        val blocks = Math.max(1, (data.size + 15) / 16)
        val complete = data.size != 0 && data.size % 16 == 0
        val last = ByteArray(16)
        val lastStart = (blocks - 1) * 16
        System.arraycopy(data, lastStart, last, 0, data.size - lastStart)
        if (!complete) last[data.size - lastStart] = 128.toByte()
        xor(last, (if (complete) k1 else k2))
        var state = ByteArray(16)
        for (i in 0 until blocks - 1) {
            val block = Arrays.copyOfRange(data, i * 16, i * 16 + 16)
            xor(block, state)
            state = aes.doFinal(block)
        }
        xor(last, state)
        return aes.doFinal(last)
    }

    private fun doubleBlock(block: ByteArray): ByteArray {
        val out = ByteArray(16)
        for (i in 0 until 16) out[i] =
            ((((block[i].toInt() shl 1)) or
                    ((if (i < 15) (((block[i + 1].toInt() and 255)) ushr 7) else 0))))
                .toByte()
        if (((block[0].toInt() and 128)) != 0) out[15] = (out[15].toInt() xor 135).toByte()
        return out
    }

    private fun xor(left: ByteArray, right: ByteArray) {
        for (i in 0 until left.size) left[i] = (left[i].toInt() xor right[i].toInt()).toByte()
    }

    @JvmStatic
    fun mac8(full: ByteArray): ByteArray {
        val out = ByteArray(8)
        for (i in 0 until 8) out[i] = full[2 * i + 1]
        return out
    }

    @JvmStatic
    fun requireNtag424(iso: IsoDep, trace: StringBuilder) {
        val first = send(iso, hex("9060000000"), trace)
        status(first, 145, 175)
        if (
            first.size != 9 ||
                first[0].toInt() != 4 ||
                first[1].toInt() != 4 ||
                first[3].toInt() != 48 ||
                first[5].toInt() != 17 ||
                first[6].toInt() != 5
        )
            throw IOException("Card is not identified as NTAG 424 DNA")
        val second = send(iso, hex("90AF000000"), trace)
        status(second, 145, 175)
        if (
            second.size != 9 ||
                second[0].toInt() != 4 ||
                second[1].toInt() != 4 ||
                second[2].toInt() != 2
        )
            throw IOException("Unexpected NTAG 424 software version")
        status(send(iso, hex("90AF000000"), trace), 145, 0)
    }

    @JvmStatic
    fun rotate(input: ByteArray): ByteArray {
        val out = Arrays.copyOf(input, input.size)
        System.arraycopy(input, 1, out, 0, input.size - 1)
        out[out.size - 1] = input[0]
        return out
    }

    class Ev2Session {
        val encKey: ByteArray
        val macKey: ByteArray
        val ti: ByteArray
        var counter: Int = 0

        constructor(encKey: ByteArray, macKey: ByteArray, ti: ByteArray) {
            this.encKey = encKey
            this.macKey = macKey
            this.ti = ti
        }
    }

    @JvmStatic
    fun authenticateEv2First(
        iso: IsoDep,
        keyNo: Int,
        key: ByteArray,
        trace: StringBuilder,
    ): Ev2Session {
        if (key.size != 16 || keyNo < 0 || keyNo > 15)
            throw IllegalArgumentException("EV2 key is 16 bytes; key number is 0\u201315")
        val first = send(iso, apdu(144, 113, 0, 0, byteArrayOf(keyNo.toByte(), 0)), trace)
        status(first, 145, 175)
        if (first.size != 18) throw IOException("Expected encrypted 16-byte RndB")
        val rndB = aesCbc(key, ByteArray(16), Arrays.copyOf(first, 16), true)
        val rndA = ByteArray(16)
        SecureRandom().nextBytes(rndA)
        val challenge = join(rndA, rotate(rndB))
        val encrypted = aesCbc(key, ByteArray(16), challenge, false)
        val second = send(iso, apdu(144, 175, 0, 0, encrypted), trace)
        status(second, 145, 0)
        if (second.size != 34) throw IOException("Expected encrypted 32-byte EV2 response")
        val plain = aesCbc(key, ByteArray(16), Arrays.copyOf(second, 32), true)
        if (!MessageDigest.isEqual(rotate(rndA), Arrays.copyOfRange(plain, 4, 20)))
            throw IOException("EV2 mutual authentication failed: RndA mismatch")
        val ti = Arrays.copyOf(plain, 4)
        return Ev2Session(
            cmac(key, sessionVector(rndA, rndB, true)),
            cmac(key, sessionVector(rndA, rndB, false)),
            ti,
        )
    }

    private fun sessionVector(a: ByteArray, b: ByteArray, enc: Boolean): ByteArray {
        val sv = ByteArray(32)
        sv[0] = ((if (enc) 165 else 90)).toByte()
        sv[1] = ((if (enc) 90 else 165)).toByte()
        sv[3] = 1
        sv[5] = 128.toByte()
        System.arraycopy(a, 0, sv, 6, 2)
        for (i in 0 until 6) sv[8 + i] = ((a[2 + i].toInt() xor b[i].toInt())).toByte()
        System.arraycopy(b, 6, sv, 14, 10)
        System.arraycopy(a, 8, sv, 24, 8)
        return sv
    }

    @JvmStatic
    fun verifySunPlain(
        key: ByteArray,
        uid: ByteArray,
        counter: ByteArray,
        macInput: ByteArray,
        suppliedMac: ByteArray,
    ): Boolean {
        if (key.size != 16 || uid.size != 7 || counter.size != 3 || suppliedMac.size != 8)
            throw IllegalArgumentException(
                "SUN requires AES-128 key, 7-byte UID, 3-byte counter, 8-byte CMAC"
            )
        val sv2 = join(byteArrayOf(60, 195.toByte(), 0, 1, 0, 128.toByte()), uid, counter)
        val sessionKey = cmac(key, sv2)
        return MessageDigest.isEqual(mac8(cmac(sessionKey, macInput)), suppliedMac)
    }

    private fun le3(value: Int): ByteArray {
        return byteArrayOf(value.toByte(), ((value ushr 8)).toByte(), ((value ushr 16)).toByte())
    }

    private fun counterBytes(value: Int): ByteArray {
        return byteArrayOf(value.toByte(), ((value ushr 8)).toByte())
    }

    @JvmStatic
    fun securePayload(
        session: Ev2Session,
        ins: Int,
        header: ByteArray,
        plainData: ByteArray?,
    ): ByteArray {
        var encrypted = ByteArray(0)
        if (plainData != null) {
            val ivInput = ByteArray(16)
            ivInput[0] = 165.toByte()
            ivInput[1] = 90
            System.arraycopy(session.ti, 0, ivInput, 2, 4)
            System.arraycopy(counterBytes(session.counter), 0, ivInput, 6, 2)
            val iv = aesCbc(session.encKey, ByteArray(16), ivInput, false)
            val padded = ((plainData.size + 16) / 16) * 16
            val data = Arrays.copyOf(plainData, padded)
            data[plainData.size] = 128.toByte()
            encrypted = aesCbc(session.encKey, iv, data, false)
        }
        val macInput =
            join(
                byteArrayOf(ins.toByte()),
                counterBytes(session.counter),
                session.ti,
                header,
                encrypted,
            )
        return join(header, encrypted, mac8(cmac(session.macKey, macInput)))
    }

    @JvmStatic
    fun secureCommand(
        iso: IsoDep,
        session: Ev2Session,
        ins: Int,
        header: ByteArray,
        plainData: ByteArray,
        trace: StringBuilder,
    ): ByteArray {
        val payload = securePayload(session, ins, header, plainData)
        val response = send(iso, apdu(144, ins, 0, 0, payload), trace)
        status(response, 145, 0)
        if (response.size < 10) throw IOException("Missing secure response CMAC")
        val next = session.counter + 1
        val responseData = Arrays.copyOf(response, response.size - 10)
        val expected =
            mac8(
                cmac(
                    session.macKey,
                    join(byteArrayOf(0), counterBytes(next), session.ti, responseData),
                )
            )
        val actual = Arrays.copyOfRange(response, response.size - 10, response.size - 2)
        if (!MessageDigest.isEqual(expected, actual)) throw IOException("Card response CMAC failed")
        session.counter = next
        return responseData
    }

    @JvmStatic
    fun writeNdef(iso: IsoDep, session: Ev2Session, ndefFile: ByteArray, trace: StringBuilder) {
        if (ndefFile.size > 256)
            throw IllegalArgumentException("NTAG 424 DNA NDEF file exceeds 256 bytes")
        secureCommand(iso, session, 141, join(byteArrayOf(2), le3(0), le3(2)), ByteArray(2), trace)
        for (offset in 2 until ndefFile.size step 32) {
            val chunk = Arrays.copyOfRange(ndefFile, offset, Math.min(offset + 32, ndefFile.size))
            val header = join(byteArrayOf(2), le3(offset), le3(chunk.size))
            secureCommand(iso, session, 141, header, chunk, trace)
        }
        secureCommand(
            iso,
            session,
            141,
            join(byteArrayOf(2), le3(0), le3(2)),
            Arrays.copyOf(ndefFile, 2),
            trace,
        )
    }

    @JvmStatic
    fun enablePlainSun(
        iso: IsoDep,
        session: Ev2Session,
        uidOffset: Int,
        counterOffset: Int,
        macInputOffset: Int,
        macOffset: Int,
        fileReadKeyNo: Int,
        trace: StringBuilder,
    ) {
        if (fileReadKeyNo < 0 || fileReadKeyNo > 4)
            throw IllegalArgumentException("SDM file read key number is 0\u20134")
        val settings =
            join(
                byteArrayOf(
                    64,
                    0,
                    224.toByte(),
                    193.toByte(),
                    255.toByte(),
                    ((224 or fileReadKeyNo)).toByte(),
                ),
                le3(uidOffset),
                le3(counterOffset),
                le3(macInputOffset),
                le3(macOffset),
            )
        secureCommand(iso, session, 95, byteArrayOf(2), settings, trace)
    }
}
