package com.pathsense.ai.data.remote

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.pathsense.ai.BuildConfig
import com.pathsense.ai.data.local.SessionPreferences
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class RetrofitClientFactory(
    private val preferences: SessionPreferences
) {
    private val gson: Gson = GsonBuilder().create()

    @Volatile
    private var cachedBaseUrl: String? = null

    @Volatile
    private var cachedService: PathSenseApiService? = null

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            redactHeader("Cookie")
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(preferences))
            .addInterceptor(logging)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    @Synchronized
    fun service(): PathSenseApiService {
        val baseUrl = preferences.serverBaseUrl
        val existing = cachedService
        if (existing != null && cachedBaseUrl == baseUrl) {
            return existing
        }
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
        val created = retrofit.create(PathSenseApiService::class.java)
        cachedBaseUrl = baseUrl
        cachedService = created
        return created
    }

    companion object {
        fun parseErrorMessage(response: Response<*>): String {
            val raw = try {
                response.errorBody()?.string()
            } catch (_: Exception) {
                null
            }
            if (raw.isNullOrBlank()) {
                return "Server returned HTTP ${response.code()}"
            }
            return try {
                val map = Gson().fromJson(raw, Map::class.java)
                val detail = map["detail"]
                when (detail) {
                    is String -> detail
                    is List<*> -> detail.mapNotNull { item ->
                        (item as? Map<*, *>)?.get("msg")?.toString()
                    }.joinToString("; ").ifBlank { "Validation failed (${response.code()})" }
                    else -> "Request failed (${response.code()})"
                }
            } catch (_: Exception) {
                "Server error (${response.code()})"
            }
        }
    }
}
