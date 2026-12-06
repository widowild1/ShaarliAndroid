package com.straangli.shaarli.data

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ShaarliJwt {
    private const val HEADER_JSON = """{"typ":"JWT","alg":"HS512"}"""

    fun generateToken(
        apiSecret: String,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        ttlSeconds: Long = 300L
    ): String {
        val cleanSecret = apiSecret.trim()
        require(cleanSecret.isNotEmpty()) { "Clé secrète API vide." }

        val encoder = Base64.getUrlEncoder().withoutPadding()
        val payloadJson = """{"iat":$epochSeconds,"exp":${epochSeconds + ttlSeconds}}"""

        val headerB64 = encoder.encodeToString(HEADER_JSON.toByteArray(StandardCharsets.UTF_8))
        val payloadB64 = encoder.encodeToString(payloadJson.toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$headerB64.$payloadB64"

        val mac = Mac.getInstance("HmacSHA512")
        val secretKey = SecretKeySpec(cleanSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA512")
        mac.init(secretKey)
        val signature = mac.doFinal(signingInput.toByteArray(StandardCharsets.UTF_8))
        val signatureB64 = encoder.encodeToString(signature)

        return "$signingInput.$signatureB64"
    }
}