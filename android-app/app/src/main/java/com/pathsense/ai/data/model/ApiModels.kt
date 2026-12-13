package com.pathsense.ai.data.model

import com.google.gson.annotations.SerializedName

data class RegisterRequest(
    val email: String,
    @SerializedName("display_name") val displayName: String,
    val password: String
)

data class LoginRequest(
    val email: String,
    val password: String
)

data class UserRead(
    val id: String,
    val email: String,
    @SerializedName("display_name") val displayName: String,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("created_at") val createdAt: String
)

data class TokenResponse(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String,
    @SerializedName("expires_in") val expiresIn: Int,
    val user: UserRead
)

data class MessageResponse(
    val message: String
)

data class HealthResponse(
    val status: String
)

data class UserPreferenceRead(
    val id: String,
    @SerializedName("user_id") val userId: String,
    @SerializedName("accessible_mode") val accessibleMode: Boolean,
    @SerializedName("voice_guidance_enabled") val voiceGuidanceEnabled: Boolean,
    @SerializedName("notification_radius_m") val notificationRadiusM: Int,
    @SerializedName("min_severity") val minSeverity: String,
    @SerializedName("category_filters") val categoryFilters: List<String>,
    @SerializedName("updated_at") val updatedAt: String
)

data class UserPreferenceUpdate(
    @SerializedName("accessible_mode") val accessibleMode: Boolean? = null,
    @SerializedName("voice_guidance_enabled") val voiceGuidanceEnabled: Boolean? = null,
    @SerializedName("notification_radius_m") val notificationRadiusM: Int? = null,
    @SerializedName("min_severity") val minSeverity: String? = null,
    @SerializedName("category_filters") val categoryFilters: List<String>? = null
)

data class HazardCategoryRead(
    val slug: String,
    val name: String
)

data class HazardCreateRequest(
    val category: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val severity: String = "MEDIUM",
    val confidence: Double = 0.85,
    val direction: String? = null,
    @SerializedName("distance_category") val distanceCategory: String? = null,
    @SerializedName("expires_at") val expiresAt: String? = null
)

data class HazardRead(
    val id: String,
    val category: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val severity: String,
    val confidence: Double,
    val direction: String?,
    @SerializedName("distance_category") val distanceCategory: String?,
    @SerializedName("verification_status") val verificationStatus: String,
    val status: String,
    @SerializedName("reporter_id") val reporterId: String,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("updated_at") val updatedAt: String,
    @SerializedName("expires_at") val expiresAt: String?,
    @SerializedName("distance_m") val distanceM: Double?
)

data class HazardListResponse(
    val items: List<HazardRead>,
    val total: Int,
    val limit: Int,
    val offset: Int
)

data class ReportSubmissionResponse(
    val hazard: HazardRead,
    @SerializedName("possible_duplicate_ids") val possibleDuplicateIds: List<String>
)

data class VerificationCreateRequest(
    val status: String,
    val note: String? = null
)

data class VerificationRead(
    val id: String,
    @SerializedName("hazard_id") val hazardId: String,
    @SerializedName("verifier_id") val verifierId: String,
    val status: String,
    val note: String?,
    @SerializedName("created_at") val createdAt: String
)

data class GeoLocationDto(
    val latitude: Double,
    val longitude: Double
)

data class AIDetectedHazardDto(
    @SerializedName("class") val className: String,
    val confidence: Double,
    val direction: String,
    @SerializedName("distance_category") val distanceCategory: String,
    val severity: String,
    val bbox: List<Float>
)

data class AIDetectionCreateRequest(
    val detected: Boolean,
    val hazards: List<AIDetectedHazardDto>,
    val location: GeoLocationDto?
)

data class AIDetectionRead(
    val id: String,
    val detected: Boolean,
    val hazards: List<Map<String, Any>>,
    val latitude: Double?,
    val longitude: Double?,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("is_community_report") val isCommunityReport: Boolean
)

data class ApiValidationDetail(
    val msg: String? = null,
    val loc: List<Any>? = null
)

data class ApiErrorResponse(
    val detail: Any? = null
)
