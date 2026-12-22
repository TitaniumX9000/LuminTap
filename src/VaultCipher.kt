package net.stellafield.lumintap

import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

object VaultCipher {
    const val HEADER = "LuminTap/1/PBKDF2-SHA256/600000/AES-256-GCM"
    @Throws(javax.crypto.AEADBadTagException::class)
    fun transform(input: ByteArray, password: CharArray, seal: Boolean): ByteArray {
        require(seal || input.size >= 44)
        val prefix = if (seal) ByteArray(28).also { SecureRandom().nextBytes(it) } else input.copyOf(28)
        val spec = PBEKeySpec(password, prefix.copyOf(16), 600000, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(if (seal) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE,
                    SecretKeySpec(key,"AES"), GCMParameterSpec(128,prefix,16,12))
                cipher.updateAAD(HEADER.toByteArray())
                return if (seal) prefix + cipher.doFinal(input) else cipher.doFinal(input,28,input.size-28)
            } finally { key.fill(0) }
        } finally { spec.clearPassword() }
    }
}
