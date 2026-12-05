package dev.pi.hub

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * 设备私钥不可用：卸载/清数据删掉了 Keystore 条目，或系统把密钥判为永久失效
 * （KeyPermanentlyInvalidatedException / UnrecoverableKeyException）。
 * 上层据此提示「重新配对」——签名校验过不去时服务端也只会回 401 bad_signature。
 */
class DeviceKeyUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 设备长期私钥（配对协议 PLAN §2/§4）：AndroidKeyStore 别名 `pi-hub-device` 里的 EC P-256，
 * purpose=SIGN、只允许 SHA256；私钥不可导出，换机/复制令牌文件都验不过签名。
 *
 * 公钥是 X.509 SubjectPublicKeyInfo（SPKI）DER；配对时把 base64 交给服务端，
 * 之后每个请求用 [sign] 出 DER 编码的 ECDSA-SHA256。
 */
object DeviceKey {
    private const val ALIAS = "pi-hub-device"
    private const val PROVIDER = "AndroidKeyStore"
    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"

    @Volatile
    private var cachedPublicKeyDer: ByteArray? = null

    @Volatile
    private var cachedPrivateKey: PrivateKey? = null

    /** SPKI DER 公钥（服务端按它算指纹短码）。 */
    fun publicKeyDer(): ByteArray {
        cachedPublicKeyDer?.let { return it }
        val encoded = try {
            val ks = loadKeyStore()
            if (!ks.containsAlias(ALIAS)) generateKeyPair()
            ks.getCertificate(ALIAS)?.publicKey?.encoded
        } catch (err: DeviceKeyUnavailableException) {
            throw err
        } catch (err: Exception) {
            throw DeviceKeyUnavailableException("读取设备公钥失败：${err.message}", err)
        } ?: throw DeviceKeyUnavailableException("设备公钥缺失（Keystore 别名 $ALIAS 没有证书）")
        cachedPublicKeyDer = encoded
        return encoded
    }

    /** `POST /v1/pair/request` 的 `publicKey` 字段：SPKI DER 的 base64（无换行）。 */
    fun publicKeyBase64(): String = Base64.encodeToString(publicKeyDer(), Base64.NO_WRAP)

    /** 对 UTF-8 文本签名，返回 DER 编码的 ECDSA-SHA256（OkHttp 拦截器按 PLAN §2 拼原文）。 */
    fun sign(textUtf8: String): ByteArray {
        val key = privateKey()
        return try {
            Signature.getInstance(SIGNATURE_ALGORITHM).run {
                initSign(key)
                update(textUtf8.toByteArray(Charsets.UTF_8))
                sign()
            }
        } catch (err: Exception) {
            // 密钥被系统失效后 Keystore 会一直拒绝这把钥匙：丢掉缓存，让调用方走重新配对。
            cachedPrivateKey = null
            throw DeviceKeyUnavailableException("设备私钥不可用：${err.message}", err)
        }
    }

    private fun privateKey(): PrivateKey {
        cachedPrivateKey?.let { return it }
        val key = try {
            val ks = loadKeyStore()
            if (!ks.containsAlias(ALIAS)) generateKeyPair()
            ks.getKey(ALIAS, null) as? PrivateKey
        } catch (err: DeviceKeyUnavailableException) {
            throw err
        } catch (err: Exception) {
            throw DeviceKeyUnavailableException("读取设备私钥失败：${err.message}", err)
        } ?: throw DeviceKeyUnavailableException("设备私钥缺失（Keystore 别名 $ALIAS 没有条目）")
        cachedPrivateKey = key
        return key
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun generateKeyPair() {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER)
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        )
        generator.generateKeyPair()
    }
}
