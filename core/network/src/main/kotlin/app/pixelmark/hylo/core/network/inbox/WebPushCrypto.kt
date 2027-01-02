package app.pixelmark.hylo.core.network.inbox

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Generated P-256 ECDH keypair and 16-byte WebPush authentication secret for a paired device.
 */
data class WebPushKeyMaterial(
    val privateKeyPkcs8: ByteArray,
    val publicKeyUncompressed: ByteArray,
    val authSecret: ByteArray,
) {
    val p256dhBase64Url: String
        get() = WebPushCrypto.encodeBase64Url(publicKeyUncompressed)

    val authBase64Url: String
        get() = WebPushCrypto.encodeBase64Url(authSecret)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WebPushKeyMaterial) return false
        return privateKeyPkcs8.contentEquals(other.privateKeyPkcs8) &&
            publicKeyUncompressed.contentEquals(other.publicKeyUncompressed) &&
            authSecret.contentEquals(other.authSecret)
    }

    override fun hashCode(): Int {
        var result = privateKeyPkcs8.contentHashCode()
        result = 31 * result + publicKeyUncompressed.contentHashCode()
        result = 31 * result + authSecret.contentHashCode()
        return result
    }

    override fun toString(): String =
        "WebPushKeyMaterial(p256dhLen=${publicKeyUncompressed.size}, auth=<redacted>)"
}

/**
 * Pure JVM/Android RFC 8291 + RFC 8188 (`aes128gcm`) WebPush E2EE decryption/encryption plus
 * stdlib 49-byte HMAC-SHA256 wake-tickle verification matching `hermes_inbox/notify/webpush.py`.
 *
 * Uses only standard JDK/Android JCA primitives with zero third-party crypto dependencies.
 */
object WebPushCrypto {
    private const val CURVE_NAME = "secp256r1"
    private const val UNCOMPRESSED_POINT_PREFIX: Byte = 0x04
    private const val UNCOMPRESSED_POINT_SIZE = 65
    private const val AUTH_SECRET_SIZE = 16
    private const val SALT_SIZE = 16
    private const val CEK_SIZE = 16
    private const val NONCE_SIZE = 12
    private const val GCM_TAG_BITS = 128

    const val TICKLE_FRAME_SIZE = 49
    const val TICKLE_VERSION: Byte = 0x01

    private val WEBPUSH_INFO_PREFIX = "WebPush: info\u0000".toByteArray(Charsets.US_ASCII)
    private val CEK_INFO = "Content-Encoding: aes128gcm\u0000".toByteArray(Charsets.US_ASCII)
    private val NONCE_INFO = "Content-Encoding: nonce\u0000".toByteArray(Charsets.US_ASCII)
    private val WAKE_LABEL = "hermes-inbox-wake-v1".toByteArray(Charsets.US_ASCII)
    private val GATEWAY_WAKE_LABEL = "hermes-gateway-wake-v1".toByteArray(Charsets.US_ASCII)
    private val PAD_BUCKETS = intArrayOf(512, 1024, 2048, 3993)

    private val secureRandom = SecureRandom()

    fun generateKeyMaterial(): WebPushKeyMaterial {
        val keyPairGenerator = KeyPairGenerator.getInstance("EC")
        keyPairGenerator.initialize(ECGenParameterSpec(CURVE_NAME), secureRandom)
        val keyPair = keyPairGenerator.generateKeyPair()
        val publicKeyBytes = encodeUncompressedPoint(keyPair.public as ECPublicKey)
        val authSecret = ByteArray(AUTH_SECRET_SIZE).also { secureRandom.nextBytes(it) }
        return WebPushKeyMaterial(
            privateKeyPkcs8 = keyPair.private.encoded,
            publicKeyUncompressed = publicKeyBytes,
            authSecret = authSecret,
        )
    }

    fun isTickleFrame(body: ByteArray): Boolean =
        body.size == TICKLE_FRAME_SIZE && body[0] == TICKLE_VERSION

    /**
     * Verifies a 49-byte Tier B stdlib HMAC-SHA256 wake-tickle frame in constant time.
     *
     * Wire format: `0x01 || nonce(16) || delivery_id(uint64 BE, 8) || HMAC-SHA256[:24]`.
     * Returns the `deliveryId` on success, or `null` if invalid or tampered.
     */
    fun verifyTickleHmac(frame: ByteArray, authSecret: ByteArray): Long? =
        verifyTickleHmacWithLabel(frame, authSecret, WAKE_LABEL)

    /**
     * Verifies a 49-byte Hermes Gateway HMAC-SHA256 wake-tickle frame in constant time.
     *
     * Uses domain-separated label `"hermes-gateway-wake-v1"` with the same 49-byte wire format.
     */
    fun verifyGatewayTickleHmac(frame: ByteArray, authSecret: ByteArray): Long? =
        verifyTickleHmacWithLabel(frame, authSecret, GATEWAY_WAKE_LABEL)

    private fun verifyTickleHmacWithLabel(
        frame: ByteArray,
        authSecret: ByteArray,
        label: ByteArray,
    ): Long? {
        if (!isTickleFrame(frame) || authSecret.size != AUTH_SECRET_SIZE) return null
        val nonce = frame.copyOfRange(1, 17)
        val deliveryIdBe = frame.copyOfRange(17, 25)
        val receivedTag = frame.copyOfRange(25, 49)
        val expectedTag = hmacSha256(
            key = authSecret,
            data = concat(label, nonce, deliveryIdBe),
        ).copyOfRange(0, 24)
        if (!MessageDigest.isEqual(expectedTag, receivedTag)) return null
        return ByteBuffer.wrap(deliveryIdBe).long
    }

    /**
     * Constructs a 49-byte HMAC-SHA256 wake-tickle frame matching the Hermes Inbox server wire format.
     */
    fun buildTickleHmac(
        deliveryId: Long,
        authSecret: ByteArray,
        nonce: ByteArray? = null,
    ): ByteArray = buildTickleHmacWithLabel(deliveryId, authSecret, WAKE_LABEL, nonce)

    /**
     * Constructs a 49-byte HMAC-SHA256 wake-tickle frame matching the Hermes Gateway wire format.
     */
    fun buildGatewayTickleHmac(
        deliveryId: Long,
        authSecret: ByteArray,
        nonce: ByteArray? = null,
    ): ByteArray = buildTickleHmacWithLabel(deliveryId, authSecret, GATEWAY_WAKE_LABEL, nonce)

    private fun buildTickleHmacWithLabel(
        deliveryId: Long,
        authSecret: ByteArray,
        label: ByteArray,
        nonce: ByteArray? = null,
    ): ByteArray {
        require(authSecret.size == AUTH_SECRET_SIZE) { "authSecret must be $AUTH_SECRET_SIZE bytes" }
        val resolvedNonce = nonce ?: ByteArray(16).also { secureRandom.nextBytes(it) }
        require(resolvedNonce.size == 16) { "nonce must be 16 bytes" }
        val deliveryIdBe = ByteBuffer.allocate(8).putLong(deliveryId).array()
        val tag = hmacSha256(
            key = authSecret,
            data = concat(label, resolvedNonce, deliveryIdBe),
        ).copyOfRange(0, 24)
        return concat(byteArrayOf(TICKLE_VERSION), resolvedNonce, deliveryIdBe, tag)
    }

    /**
     * Decrypts an RFC 8291 + RFC 8188 `aes128gcm` WebPush payload using the device's P-256
     * key material and 16-byte authentication secret.
     */
    fun decryptAes128Gcm(
        body: ByteArray,
        privateKeyPkcs8: ByteArray,
        publicKeyUncompressed: ByteArray,
        authSecret: ByteArray,
    ): ByteArray {
        require(body.size >= SALT_SIZE + 4 + 1 + UNCOMPRESSED_POINT_SIZE + 17) {
            "aes128gcm payload too short (${body.size} bytes)"
        }
        require(
            publicKeyUncompressed.size == UNCOMPRESSED_POINT_SIZE &&
                publicKeyUncompressed[0] == UNCOMPRESSED_POINT_PREFIX,
        ) {
            "Subscriber public key must be 65-byte uncompressed P-256 point"
        }
        require(authSecret.size == AUTH_SECRET_SIZE) {
            "WebPush auth secret must be $AUTH_SECRET_SIZE bytes"
        }

        val salt = body.copyOfRange(0, SALT_SIZE)
        val keyIdLen = body[SALT_SIZE + 4].toInt() and 0xFF
        require(keyIdLen == UNCOMPRESSED_POINT_SIZE) {
            "Unsupported aes128gcm keyid length: $keyIdLen"
        }
        val headerEnd = SALT_SIZE + 5 + keyIdLen
        require(body.size > headerEnd + 16) { "aes128gcm ciphertext missing" }

        val serverPublicBytes = body.copyOfRange(SALT_SIZE + 5, headerEnd)
        val ciphertext = body.copyOfRange(headerEnd, body.size)

        val keyFactory = KeyFactory.getInstance("EC")
        val privateKey = keyFactory.generatePrivate(PKCS8EncodedKeySpec(privateKeyPkcs8)) as ECPrivateKey
        val serverPublicKey = decodeUncompressedPoint(serverPublicBytes)

        val ecdhSecret = computeEcdhSecret(privateKey, serverPublicKey)
        val keyInfo = concat(WEBPUSH_INFO_PREFIX, publicKeyUncompressed, serverPublicBytes)
        val ikm = hkdfSha256(ikm = ecdhSecret, salt = authSecret, info = keyInfo, length = 32)
        val cek = hkdfSha256(ikm = ikm, salt = salt, info = CEK_INFO, length = CEK_SIZE)
        val nonce = hkdfSha256(ikm = ikm, salt = salt, info = NONCE_INFO, length = NONCE_SIZE)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(cek, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        val padded = cipher.doFinal(ciphertext)

        var end = padded.size
        while (end > 0 && padded[end - 1] == 0.toByte()) {
            end--
        }
        require(end > 0 && padded[end - 1] == 0x02.toByte()) {
            "Invalid RFC 8188 record delimiter"
        }
        return padded.copyOfRange(0, end - 1)
    }

    /**
     * Encrypts a plaintext payload using RFC 8291 + RFC 8188 `aes128gcm` with optional bucket
     * padding matching `hermes-inbox`.
     */
    fun encryptAes128Gcm(
        plaintext: ByteArray,
        subscriberP256dhBase64Url: String,
        authSecretBase64Url: String,
        recordSize: Int = 4096,
        bucketPad: Boolean = true,
    ): ByteArray {
        val uaPublicBytes = decodeBase64Url(subscriberP256dhBase64Url)
        val authSecret = decodeBase64Url(authSecretBase64Url)
        require(
            uaPublicBytes.size == UNCOMPRESSED_POINT_SIZE &&
                uaPublicBytes[0] == UNCOMPRESSED_POINT_PREFIX,
        ) {
            "Subscriber public key must be 65-byte uncompressed P-256 point"
        }
        require(authSecret.size == AUTH_SECRET_SIZE) {
            "WebPush auth secret must be $AUTH_SECRET_SIZE bytes"
        }

        val keyPairGenerator = KeyPairGenerator.getInstance("EC")
        keyPairGenerator.initialize(ECGenParameterSpec(CURVE_NAME), secureRandom)
        val serverKeyPair = keyPairGenerator.generateKeyPair()
        val serverPublicBytes = encodeUncompressedPoint(serverKeyPair.public as ECPublicKey)
        val uaPublicKey = decodeUncompressedPoint(uaPublicBytes)

        val salt = ByteArray(SALT_SIZE).also { secureRandom.nextBytes(it) }
        val ecdhSecret = computeEcdhSecret(serverKeyPair.private as ECPrivateKey, uaPublicKey)
        val keyInfo = concat(WEBPUSH_INFO_PREFIX, uaPublicBytes, serverPublicBytes)
        val ikm = hkdfSha256(ikm = ecdhSecret, salt = authSecret, info = keyInfo, length = 32)
        val cek = hkdfSha256(ikm = ikm, salt = salt, info = CEK_INFO, length = CEK_SIZE)
        val nonce = hkdfSha256(ikm = ikm, salt = salt, info = NONCE_INFO, length = NONCE_SIZE)

        val rawLen = plaintext.size + 1
        val targetLen = if (bucketPad) {
            PAD_BUCKETS.firstOrNull { it >= rawLen } ?: rawLen
        } else {
            rawLen
        }
        val paddedRecord = ByteArray(targetLen)
        plaintext.copyInto(paddedRecord, 0)
        paddedRecord[plaintext.size] = 0x02

        val effectiveRecordSize = maxOf(recordSize, paddedRecord.size + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(cek, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        val ciphertext = cipher.doFinal(paddedRecord)

        val header = ByteBuffer.allocate(SALT_SIZE + 4 + 1 + UNCOMPRESSED_POINT_SIZE)
            .put(salt)
            .putInt(effectiveRecordSize)
            .put(UNCOMPRESSED_POINT_SIZE.toByte())
            .put(serverPublicBytes)
            .array()
        return concat(header, ciphertext)
    }

    fun encodeBase64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun decodeBase64Url(raw: String): ByteArray =
        Base64.getUrlDecoder().decode(raw.trim())

    internal fun encodeUncompressedPoint(publicKey: ECPublicKey): ByteArray {
        val x = bigIntTo32Bytes(publicKey.w.affineX)
        val y = bigIntTo32Bytes(publicKey.w.affineY)
        return ByteArray(UNCOMPRESSED_POINT_SIZE).apply {
            this[0] = UNCOMPRESSED_POINT_PREFIX
            x.copyInto(this, 1)
            y.copyInto(this, 33)
        }
    }

    internal fun decodeUncompressedPoint(encoded: ByteArray): ECPublicKey {
        require(encoded.size == UNCOMPRESSED_POINT_SIZE && encoded[0] == UNCOMPRESSED_POINT_PREFIX) {
            "Expected 65-byte uncompressed P-256 point"
        }
        val x = BigInteger(1, encoded.copyOfRange(1, 33))
        val y = BigInteger(1, encoded.copyOfRange(33, 65))
        val params = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec(CURVE_NAME))
        }.getParameterSpec(ECParameterSpec::class.java)
        val keyFactory = KeyFactory.getInstance("EC")
        return keyFactory.generatePublic(ECPublicKeySpec(ECPoint(x, y), params)) as ECPublicKey
    }

    private fun computeEcdhSecret(privateKey: ECPrivateKey, peerPublicKey: ECPublicKey): ByteArray {
        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(privateKey)
        keyAgreement.doPhase(peerPublicKey, true)
        return keyAgreement.generateSecret()
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val extractKey = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(extractKey, ikm)
        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter: Byte = 1
        while (offset < length) {
            val input = ByteArray(t.size + info.size + 1)
            t.copyInto(input, 0)
            info.copyInto(input, t.size)
            input[input.size - 1] = counter
            t = hmacSha256(prk, input)
            val copyLen = minOf(t.size, length - offset)
            t.copyInto(result, offset, 0, copyLen)
            offset += copyLen
            counter++
        }
        return result
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun bigIntTo32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        if (raw.size >= 32) {
            raw.copyInto(out, 0, raw.size - 32, raw.size)
        } else {
            raw.copyInto(out, 32 - raw.size, 0, raw.size)
        }
        return out
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (array in arrays) {
            array.copyInto(out, pos)
            pos += array.size
        }
        return out
    }
}
