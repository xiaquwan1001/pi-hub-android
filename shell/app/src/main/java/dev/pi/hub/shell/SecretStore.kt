package dev.pi.hub.shell

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * L3 设备令牌加密存储（来源 pi-hub-android/SecretStore.kt，语义不降级）。
 *
 * - 密钥在 AndroidKeyStore 里（AES-256-GCM，别名 `pi-hub-secret-key`，不可导出，不要求用户认证）；
 * - 密文 = `enc:v1:` + base64(iv || ciphertext)；明文永不落盘；
 * - 解不开（换机/Keystore 被清/密文损坏）⇒ 清键返回空串，不崩溃；
 * - 落盘格式抽成 [SecretCodec] 纯函数，JVM 单测覆盖（不依赖 Android Keystore）。
 */
internal object SecretCodec {
    const val PREFIX = "enc:v1:"
    const val IV_BYTES = 12
    const val TAG_BITS = 128

    /** iv + 密文 → `enc:v1:<base64>`。 */
    fun pack(iv: ByteArray, body: ByteArray): String {
        val blob = ByteBuffer.allocate(iv.size + body.size).put(iv).put(body).array()
        return PREFIX + Base64.getEncoder().encodeToString(blob)
    }

    /** `enc:v1:<base64>` → (iv, body)；前缀不对/坏 base64/长度不足 ⇒ null。 */
    fun unpack(stored: String): Pair<ByteArray, ByteArray>? {
        if (!stored.startsWith(PREFIX)) return null
        val blob = runCatching { Base64.getDecoder().decode(stored.removePrefix(PREFIX)) }.getOrNull() ?: return null
        if (blob.size <= IV_BYTES) return null
        return blob.copyOfRange(0, IV_BYTES) to blob.copyOfRange(IV_BYTES, blob.size)
    }
}

class SecretStore(context: Context, prefsName: String = "pi-hub-shell") {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    /** 读明文；没写过/解不开都回空串（解不开时顺带把坏键清掉）。 */
    fun read(key: String = DEFAULT_KEY): String {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(SecretCodec.PREFIX)) {
            // 旧版本直存的明文（升级路径）：读出来一次，立刻改写成密文，不丢用户配对。
            val plain = raw.trim()
            if (plain.isEmpty()) return ""
            return runCatching { write(key, plain); plain }.getOrDefault(plain)
        }
        val plain = decrypt(raw)
        if (plain == null) {
            prefs.edit().remove(key).apply()
            return ""
        }
        return plain
    }

    /** 空串 = 删除该键（解除配对）；非空 = 加密后写密文。 */
    fun write(key: String = DEFAULT_KEY, plain: String) {
        if (plain.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        prefs.edit().putString(key, encrypt(plain)).apply()
    }

    /** 明文 → `enc:v1:<base64(iv||ciphertext)>`。 */
    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return SecretCodec.pack(cipher.iv, body)
    }

    /** 密文 → 明文；格式不对/密钥不对/GCM 校验失败都返回 null。 */
    fun decrypt(stored: String): String? {
        val (iv, body) = SecretCodec.unpack(stored) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(SecretCodec.TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Keystore 里没有就在用之前生成一把（`setUserAuthenticationRequired(false)`：息屏/后台也能读）。 */
    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        const val DEFAULT_KEY = "deviceToken"
        const val ALIAS = "pi-hub-secret-key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
