package com.pathsense.ai.data.remote

import com.pathsense.ai.data.local.SessionPreferences
import okhttp3.Interceptor
import okhttp3.Response

class AuthInterceptor(
    private val preferences: SessionPreferences
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = preferences.accessToken
        if (token.isNullOrBlank()) {
            return chain.proceed(original)
        }
        val authorized = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        return chain.proceed(authorized)
    }
}
