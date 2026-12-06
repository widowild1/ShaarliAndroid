package com.straangli.shaarli.data

import okhttp3.Interceptor
import okhttp3.Response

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