package com.pathsense.ai.data.remote

import com.pathsense.ai.data.model.AIDetectionCreateRequest
import com.pathsense.ai.data.model.AIDetectionRead
import com.pathsense.ai.data.model.HazardCategoryRead
import com.pathsense.ai.data.model.HazardCreateRequest
import com.pathsense.ai.data.model.HazardListResponse
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HealthResponse
import com.pathsense.ai.data.model.LoginRequest
import com.pathsense.ai.data.model.MessageResponse
import com.pathsense.ai.data.model.RegisterRequest
import com.pathsense.ai.data.model.ReportSubmissionResponse
import com.pathsense.ai.data.model.TokenResponse
import com.pathsense.ai.data.model.UserPreferenceRead
import com.pathsense.ai.data.model.UserPreferenceUpdate
import com.pathsense.ai.data.model.UserRead
import com.pathsense.ai.data.model.VerificationCreateRequest
import com.pathsense.ai.data.model.VerificationRead
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface PathSenseApiService {

    @GET("health")
    suspend fun health(): Response<HealthResponse>

    @POST("api/auth/register")
    suspend fun register(@Body body: RegisterRequest): Response<UserRead>

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): Response<TokenResponse>

    @GET("api/auth/me")
    suspend fun getCurrentUser(): Response<UserRead>

    @POST("api/auth/logout")
    suspend fun logout(): Response<MessageResponse>

    @GET("api/users/me/preferences")
    suspend fun getPreferences(): Response<UserPreferenceRead>

    @PUT("api/users/me/preferences")
    suspend fun updatePreferences(@Body body: UserPreferenceUpdate): Response<UserPreferenceRead>

    @GET("api/hazards/categories")
    suspend fun getCategories(): Response<List<HazardCategoryRead>>

    @GET("api/hazards/nearby")
    suspend fun getNearbyHazards(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("radius_m") radiusMeters: Int = 1000,
        @Query("category") category: String? = null,
        @Query("severity") severity: String? = null
    ): Response<List<HazardRead>>

    @GET("api/hazards")
    suspend fun listHazards(
        @Query("category") category: String? = null,
        @Query("severity") severity: String? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0
    ): Response<HazardListResponse>

    @POST("api/hazards")
    suspend fun createHazard(@Body body: HazardCreateRequest): Response<HazardRead>

    @POST("api/reports")
    suspend fun submitReport(@Body body: HazardCreateRequest): Response<ReportSubmissionResponse>

    @POST("api/hazards/{hazardId}/verification")
    suspend fun verifyHazard(
        @Path("hazardId") hazardId: String,
        @Body body: VerificationCreateRequest
    ): Response<VerificationRead>

    @POST("api/ai/detections")
    suspend fun recordAiDetection(@Body body: AIDetectionCreateRequest): Response<AIDetectionRead>
}
