package net.stellafield.lumintap

import android.content.Context
import android.net.ssl.SSLSockets
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.wirelessdebug.service.Spake2
import java.io.*
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.*
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.*
import javax.security.auth.x500.X500Principal

// One interactive pairing, one fixed grant for this app, no general shell or remote address.
internal class LocalPairing(private val app: Context, private val revoke: Boolean = false) {
    @Volatile private var cancelled = false
    @Volatile private var socket: Socket? = null
    var paired = false
        private set

    fun cancel() {
        cancelled = true
        runCatching { socket?.close() }
    }

    fun run(port: Int, pairing: Int, digits: ByteArray): Boolean {
        require(port in 1024..65535 && pairing in 1024..65535 && pairing != port)
        require(digits.size == 6 && digits.all { it in 48..57 })
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "LuminTap.pair." + java.util.UUID.randomUUID()
        try {
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048).setCertificateSubject(X500Principal("CN=LuminTap"))
                // Conscrypt supplies the already encoded TLS 1.3 RSA-PSS signature input.
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setDigests(KeyProperties.DIGEST_NONE,"SHA-256","SHA-384","SHA-512")
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .build()
            val generator = KeyPairGenerator.getInstance("RSA","AndroidKeyStore")
            generator.initialize(spec)
            val pair = generator.generateKeyPair()
            val certificate = keys.getCertificate(alias) as X509Certificate
            val tls = context(pair.private, certificate)
            val pub = publicKey(certificate.publicKey as RSAPublicKey)
            connect(pairing).use { raw ->
                wrap(tls,raw).use { secure ->
                    val material = requireNotNull(SSLSockets.exportKeyingMaterial(secure, "adb-label\u0000", null, 64))
                    val input = DataInputStream(secure.inputStream)
                    val output = DataOutputStream(secure.outputStream)
                    fun exchange(type: Int, payload: ByteArray): ByteArray {
                        output.writeByte(1)
                        output.writeByte(type)
                        output.writeInt(payload.size)
                        output.write(payload)
                        output.flush()
                        check(input.readUnsignedByte() == 1 && input.readUnsignedByte() == type)
                        val size = input.readInt()
                        require(size == if (type == 0) 32 else 8208)
                        return ByteArray(size).also { input.readFully(it) }
                    }
                    val client = Spake2.newClient()
                    val password = digits + material
                    val request = try { client.generateMsg(password) } finally { password.fill(0) }
                    val shared = client.processMsg(exchange(0, request),64)
                    val key = sessionKey(shared)
                    shared.fill(0)
                    val info = ByteArray(8192)
                    pub.copyInto(info,1)
                    val response = exchange(1, transform(key, Cipher.ENCRYPT_MODE, info))
                    check(transform(key, Cipher.DECRYPT_MODE, response).size == info.size)
                    paired = true
                }
            }
            connect(port).use { raw ->
                val hello = Wire(raw)
                hello.send("CNXN",0x01000001,4096,"host::\u0000")
                check(hello.receive().op == "STLS")
                hello.send("STLS",0x01000000,0)
                wrap(tls,raw).use { secure ->
                    val channel = Wire(secure)
                    check(channel.receive().op == "CNXN")
                    check(!cancelled)
                    check(!revoke || AccessOptions.safeToRevoke(app))
                    channel.send("OPEN",1,0,"shell:" + AccessOptions.command(app,revoke).joinToString(" ") + " && echo LUMIN_OK\u0000")
                    val result = StringBuilder()
                    for (n in 0..32) {
                        val frame = channel.receive()
                        check(frame.remote == 1)
                        when (frame.op) {
                            "CLSE" -> break
                            "OKAY" -> Unit
                            "WRTE" -> {
                                require(result.length + frame.payload.size <= 4096)
                                result.append(String(frame.payload, Charsets.US_ASCII))
                                channel.send("OKAY",1,frame.local)
                            }
                            else -> error("Unexpected ADB frame")
                        }
                    }
                    check(result.toString().trim() == "LUMIN_OK")
                }
            }
            return AccessBackend(app).hasWriteSecureSettings() != revoke
        } finally {
            digits.fill(0)
            cancel()
            keys.deleteEntry(alias)
        }
    }

    private fun connect(port: Int): Socket {
        val raw = Socket()
        socket = raw
        check(!cancelled)
        raw.soTimeout = 8000
        raw.connect(InetSocketAddress("127.0.0.1",port),3000)
        return raw
    }

    private fun wrap(tls: SSLContext, raw: Socket): SSLSocket {
        val ssl = tls.socketFactory.createSocket(raw,"127.0.0.1",raw.port,true) as SSLSocket
        ssl.enabledProtocols = arrayOf("TLSv1.3")
        ssl.startHandshake()
        return ssl
    }

    // adbd uses self-signed, ephemeral certificates. The pairing code authenticates
    // the TLS exporter. The grant is verified independently through PackageManager.
    private fun context(privateKey: PrivateKey, cert: X509Certificate): SSLContext {
        val km = object : X509ExtendedKeyManager() {
            override fun getClientAliases(type: String?, issuers: Array<out Principal>?) = arrayOf("client")
            override fun chooseClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = "client"
            override fun chooseEngineClientAlias(types: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = "client"
            override fun getCertificateChain(alias: String?) = arrayOf(cert)
            override fun getPrivateKey(alias: String?) = privateKey
            override fun getServerAliases(type: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun chooseServerAlias(type: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
        }
        val local = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, auth: String?) = error("Client only")
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, auth: String?) {
                require(!chain.isNullOrEmpty() && socket?.inetAddress?.isLoopbackAddress == true)
            }
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(km),arrayOf(local),SecureRandom()) }
    }

    private fun publicKey(key: RSAPublicKey): ByteArray {
        val n = key.modulus
        require(n.bitLength() == 2048)
        fun le(value: BigInteger) = value.toByteArray().reversedArray().copyOf(256)
        val data = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        data.putInt(64).putInt(-n.modInverse(BigInteger.ONE.shiftLeft(32)).toInt())
            .put(le(n)).put(le(BigInteger.ONE.shiftLeft(4096).mod(n))).putInt(key.publicExponent.toInt())
        return Base64.getEncoder().encode(data.array()) + " LuminTap@localhost".toByteArray()
    }

    private fun sessionKey(shared: ByteArray): SecretKeySpec {
        fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key,"HmacSHA256"))
            doFinal(data)
        }
        val prk = hmac(ByteArray(32), shared)
        return SecretKeySpec(hmac(prk,"adb pairing_auth aes-128-gcm key\u0001".toByteArray()),0,16,"AES")
    }

    private fun transform(key: SecretKeySpec, mode: Int, data: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode,key,GCMParameterSpec(128,ByteArray(12)))
            doFinal(data)
        }

    private class Wire(s: Socket) {
        private val input = DataInputStream(s.inputStream)
        private val output = s.outputStream
        class Frame(val op: String, val local: Int, val remote: Int, val payload: ByteArray)

        fun send(op: String, first: Int, second: Int, value: String = "") {
            val body = value.toByteArray()
            val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            header.put(op.toByteArray()).putInt(first).putInt(second).putInt(body.size)
                .putInt(body.sumOf { it.toInt() and 255 }).putInt(header.getInt(0).inv())
            output.write(header.array())
            output.write(body)
            output.flush()
        }

        fun receive(): Frame {
            val bytes = ByteArray(24)
            input.readFully(bytes)
            val h = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(h.getInt(0).inv() == h.getInt(20))
            val n = h.getInt(12)
            require(n in 0..65536)
            val payload = ByteArray(n)
            input.readFully(payload)
            return Frame(String(bytes,0,4,Charsets.US_ASCII),h.getInt(4),h.getInt(8),payload)
        }
    }
}
