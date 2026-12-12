/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.together

import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class TogetherE2eeIdentity(
    val keyPair: KeyPair,
    val publicKeyBase64: String,
)

object TogetherCrypto {
    private const val EcCurve = "secp256r1"
    private const val AesCipher = "AES/GCM/NoPadding"
    private const val GcmTagBits = 128
    private const val GcmIvBytes = 12
    private const val AesKeyBytes = 32

    private val secureRandom = SecureRandom()

    fun generateIdentityKeyPair(): TogetherE2eeIdentity {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EcCurve), secureRandom)
        val keyPair = generator.generateKeyPair()
        val pubB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        return TogetherE2eeIdentity(keyPair = keyPair, publicKeyBase64 = pubB64)
    }

    fun serializeIdentity(identity: TogetherE2eeIdentity): String {
        val privB64 = Base64.encodeToString(identity.keyPair.private.encoded, Base64.NO_WRAP)
        return "$privB64|${identity.publicKeyBase64}"
    }

    fun deserializeIdentity(raw: String?): TogetherE2eeIdentity? {
        val clean = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val parts = clean.split('|')
        if (parts.size != 2) return null
        return runCatching {
            val privBytes = Base64.decode(parts[0], Base64.NO_WRAP)
            val pubBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val kf = KeyFactory.getInstance("EC")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
            val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
            TogetherE2eeIdentity(
                keyPair = java.security.KeyPair(pub, priv),
                publicKeyBase64 = parts[1],
            )
        }.getOrNull()
    }

    fun derivePeerKey(clientId: String?): String {
        val clean = clientId?.trim().orEmpty()
        if (clean.isBlank()) return ""
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest("ozone-peer-v1|$clean".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun deriveInboxKey(
        myPrivateKey: PrivateKey,
        peerPublicKeyBase64: String,
        peerKeyA: String,
        peerKeyB: String,
    ): SecretKey {
        val peerKeyBytes = Base64.decode(peerPublicKeyBase64.trim(), Base64.NO_WRAP)
        val peerPubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerKeyBytes))
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(peerPubKey, true)
        val sharedSecret = agreement.generateSecret()

        val (first, second) =
            if (peerKeyA <= peerKeyB) peerKeyA to peerKeyB else peerKeyB to peerKeyA
        val prk = hmacSha256(key = "ozone-inbox-salt-v1".toByteArray(Charsets.UTF_8), data = sharedSecret)
        val info = "ozone-inbox-v1|$first|$second".toByteArray(Charsets.UTF_8) + byteArrayOf(0x01)
        val okm = hmacSha256(key = prk, data = info)
        sharedSecret.fill(0)
        prk.fill(0)
        return SecretKeySpec(okm, "AES")
    }

    fun encryptInboxPayload(
        key: SecretKey,
        payload: TogetherChatPlaintextPayload,
        senderPeerKey: String,
        recipientPeerKey: String,
        messageId: String,
    ): Pair<String, String> {
        val jsonBytes =
            TogetherJson.json
                .encodeToString(TogetherChatPlaintextPayload.serializer(), payload)
                .toByteArray(Charsets.UTF_8)
        return encryptBytes(
            key = key,
            plaintext = jsonBytes,
            aad = "inbox|$senderPeerKey|$recipientPeerKey|$messageId",
        )
    }

    fun decryptInboxPayload(
        key: SecretKey,
        ivBase64: String,
        ciphertextBase64: String,
        senderPeerKey: String,
        recipientPeerKey: String,
        messageId: String,
    ): TogetherChatPlaintextPayload {
        val plainBytes =
            decryptBytes(
                key = key,
                ivBase64 = ivBase64,
                ciphertextBase64 = ciphertextBase64,
                aad = "inbox|$senderPeerKey|$recipientPeerKey|$messageId",
            )
        return TogetherJson.json.decodeFromString(
            TogetherChatPlaintextPayload.serializer(),
            plainBytes.toString(Charsets.UTF_8),
        )
    }

    fun generateRoomAesKey(): SecretKey {
        val keyBytes = ByteArray(AesKeyBytes)
        secureRandom.nextBytes(keyBytes)
        return SecretKeySpec(keyBytes, "AES")
    }

    fun deriveDmKey(
        myPrivateKey: PrivateKey,
        peerPublicKeyBase64: String,
        sessionId: String,
        participantA: String,
        participantB: String,
    ): SecretKey {
        val peerKeyBytes = Base64.decode(peerPublicKeyBase64.trim(), Base64.NO_WRAP)
        val peerPubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerKeyBytes))
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(peerPubKey, true)
        val sharedSecret = agreement.generateSecret()

        val (first, second) =
            if (participantA <= participantB) participantA to participantB else participantB to participantA
        val prk = hmacSha256(key = sessionId.toByteArray(Charsets.UTF_8), data = sharedSecret)
        val info = "ozone-together-dm-v1|$first|$second".toByteArray(Charsets.UTF_8) + byteArrayOf(0x01)
        val okm = hmacSha256(key = prk, data = info)
        sharedSecret.fill(0)
        prk.fill(0)
        return SecretKeySpec(okm, "AES")
    }

    fun wrapRoomKey(
        dmKey: SecretKey,
        roomKey: SecretKey,
        sessionId: String,
        senderId: String,
        recipientId: String,
        keyVersion: Int,
    ): Pair<String, String> =
        encryptBytes(
            key = dmKey,
            plaintext = roomKey.encoded,
            aad = "room-key|$sessionId|$senderId|$recipientId|$keyVersion",
        )

    fun unwrapRoomKey(
        dmKey: SecretKey,
        ivBase64: String,
        ciphertextBase64: String,
        sessionId: String,
        senderId: String,
        recipientId: String,
        keyVersion: Int,
    ): SecretKey {
        val raw =
            decryptBytes(
                key = dmKey,
                ivBase64 = ivBase64,
                ciphertextBase64 = ciphertextBase64,
                aad = "room-key|$sessionId|$senderId|$recipientId|$keyVersion",
            )
        require(raw.size == AesKeyBytes) { "Invalid room key length" }
        return SecretKeySpec(raw, "AES")
    }

    fun encryptPayload(
        key: SecretKey,
        payload: TogetherChatPlaintextPayload,
        sessionId: String,
        senderId: String,
        scope: TogetherChatScope,
        recipientId: String?,
        keyVersion: Int,
    ): Pair<String, String> {
        val jsonBytes =
            TogetherJson.json
                .encodeToString(TogetherChatPlaintextPayload.serializer(), payload)
                .toByteArray(Charsets.UTF_8)
        return encryptBytes(
            key = key,
            plaintext = jsonBytes,
            aad = payloadAad(sessionId, senderId, scope, recipientId, keyVersion),
        )
    }

    fun decryptPayload(
        key: SecretKey,
        ivBase64: String,
        ciphertextBase64: String,
        sessionId: String,
        senderId: String,
        scope: TogetherChatScope,
        recipientId: String?,
        keyVersion: Int,
    ): TogetherChatPlaintextPayload {
        val plainBytes =
            decryptBytes(
                key = key,
                ivBase64 = ivBase64,
                ciphertextBase64 = ciphertextBase64,
                aad = payloadAad(sessionId, senderId, scope, recipientId, keyVersion),
            )
        return TogetherJson.json.decodeFromString(
            TogetherChatPlaintextPayload.serializer(),
            plainBytes.toString(Charsets.UTF_8),
        )
    }

    fun computeDmSafetyCode(
        myPublicKeyBase64: String,
        peerPublicKeyBase64: String,
        sessionId: String,
    ): String {
        val (first, second) =
            if (myPublicKeyBase64 <= peerPublicKeyBase64) {
                myPublicKeyBase64 to peerPublicKeyBase64
            } else {
                peerPublicKeyBase64 to myPublicKeyBase64
            }
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest("$sessionId|$first|$second".toByteArray(Charsets.UTF_8))
        return formatFingerprint(digest)
    }

    fun computeRoomSafetyCode(
        roomKey: SecretKey,
        sessionId: String,
    ): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("$sessionId|".toByteArray(Charsets.UTF_8))
        md.update(roomKey.encoded)
        return formatFingerprint(md.digest())
    }

    private fun payloadAad(
        sessionId: String,
        senderId: String,
        scope: TogetherChatScope,
        recipientId: String?,
        keyVersion: Int,
    ): String = "chat|$sessionId|$senderId|${scope.name}|${recipientId.orEmpty()}|$keyVersion"

    private fun encryptBytes(
        key: SecretKey,
        plaintext: ByteArray,
        aad: String,
    ): Pair<String, String> {
        val iv = ByteArray(GcmIvBytes)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AesCipher)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GcmTagBits, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)
        return Base64.encodeToString(iv, Base64.NO_WRAP) to
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    private fun decryptBytes(
        key: SecretKey,
        ivBase64: String,
        ciphertextBase64: String,
        aad: String,
    ): ByteArray {
        val iv = Base64.decode(ivBase64.trim(), Base64.NO_WRAP)
        val ciphertext = Base64.decode(ciphertextBase64.trim(), Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AesCipher)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GcmTagBits, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    private fun hmacSha256(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun formatFingerprint(digest: ByteArray): String =
        (0 until 12 step 2)
            .joinToString(" • ") { idx ->
                val b1 = digest[idx].toInt() and 0xFF
                val b2 = digest[idx + 1].toInt() and 0xFF
                String.format("%02X%02X", b1, b2)
            }
}
