package com.straangli.shaarli.data

import android.util.Base64
import okhttp3.Interceptor
import okhttp3.Response
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ShaarliJwtSigner {

    private fun base64UrlEncode(bytes: ByteArray): String =
        Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

    fun createHs512Token(
        apiSecret: String,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        quoteSecretAsJsonString: Boolean = true
    ): String {
        val cleanSecret = apiSecret.trim()
        require(cleanSecret.isNotEmpty()) { "API secret is blank" }

        val headerJson = """{"alg":"HS512","typ":"JWT"}"""
        val payloadJson = """{"iat":$epochSeconds}"""

        val encodedHeader = base64UrlEncode(headerJson.toByteArray(Charsets.UTF_8))
        val encodedPayload = base64UrlEncode(payloadJson.toByteArray(Charsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"

        val hmacKey = if (quoteSecretAsJsonString) "\"$cleanSecret\"" else cleanSecret
        val mac = Mac.getInstance("HmacSHA512").apply {
            init(SecretKeySpec(hmacKey.toByteArray(Charsets.UTF_8), "HmacSHA512"))
        }
        val signature = mac.doFinal(signingInput.toByteArray(Charsets.UTF_8))
        val encodedSignature = base64UrlEncode(signature)

        return "$signingInput.$encodedSignature"
    }

    fun createToken(
        apiSecret: String,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        quoteSecretAsJsonString: Boolean = true
    ): String = createHs512Token(apiSecret, epochSeconds, quoteSecretAsJsonString)
}

class ShaarliJwtInterceptor(
    private val secretProvider: () -> String,
    private val quoteSecretAsJsonString: Boolean = true
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val secret = secretProvider().trim()

        val requestBuilder = originalRequest.newBuilder()
            .header("Accept", "application/json")

        if (secret.isNotEmpty() && originalRequest.header("Authorization").isNullOrBlank()) {
            val token = ShaarliJwtSigner.createToken(
                apiSecret = secret,
                quoteSecretAsJsonString = quoteSecretAsJsonString
            )
            requestBuilder.header("Authorization", "Bearer $token")
        }

        return chain.proceed(requestBuilder.build())
    }
}