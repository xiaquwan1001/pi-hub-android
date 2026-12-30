package dev.pi.hub

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 设备令牌的加密存储（PLAN auth-simple §1.6）。
 *
 * - 密钥在 AndroidKeyStore 里（AES-256-GCM，别名 `pi-hub-secret-key`，不可导出，不要求用户认证）；
 * - 密文 = `enc:v1:` + base64(iv || ciphertext)，写回**现有** SharedPreferences 键（默认 `deviceToken`）；
 * - 解密失败（换机/Keystore 被清/密文损坏）⇒ 当作未配对：清键并返回空串，**绝不崩溃**；
 * - 不引第三方依赖：只用 `javax.crypto` + `AndroidKeyStore`。
 *
 * 明文永远不会落进 prefs（写入只有 [encrypt] 一条路径）。
 */
class SecretStore(context: Context, prefsName: String = "pi-hub") {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    /** 读明文；没写过/解不开都回空串（解不开时顺带把坏键清掉）。 */
    fun read(key: String = DEFAULT_KEY): String {
        val raw = prefs.getString(key, "").orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(PREFIX)) {
            // 旧版本直存的明文（升级路径）：读出来一次，立刻改写成密文，不丢用户的配对。
            val plain = raw.trim()
            if (plain.isEmpty()) return ""
            return runCatching { write(key, plain); plain }.getOrDefault(plain)
        }
        val plain = decrypt(raw)
        if (plain == null) {
            // 解不开 ⇒ 视为未配对；清键让下一次配对从干净状态开始。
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
        val stored = encrypt(plain)
        prefs.edit().putString(key, stored).apply()
    }

    /** 明文 → `enc:v1:<base64(iv||ciphertext)>`。 */
    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val blob = ByteBuffer.allocate(iv.size + body.size).put(iv).put(body).array()
        return PREFIX + Base64.encodeToString(blob, Base64.NO_WRAP)
    }

    /** 密文 → 明文；格式不对/密钥不对/GCM 校验失败都返回 null（调用方当未配对处理）。 */
    fun decrypt(stored: String): String? {
        if (!stored.startsWith(PREFIX)) return null
        return runCatching {
            val blob = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            if (blob.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES),
            )
            val plain = cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
            String(plain, Charsets.UTF_8)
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
        /** 版本前缀：以后换算法/换 IV 长度靠它区分。 */
        const val PREFIX = "enc:v1:"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
