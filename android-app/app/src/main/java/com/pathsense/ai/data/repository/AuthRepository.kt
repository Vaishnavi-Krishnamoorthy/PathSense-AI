package com.pathsense.ai.data.repository

import com.pathsense.ai.data.local.SessionPreferences
import com.pathsense.ai.data.model.LoginRequest
import com.pathsense.ai.data.model.RegisterRequest
import com.pathsense.ai.data.model.UserPreferenceRead
import com.pathsense.ai.data.model.UserPreferenceUpdate
import com.pathsense.ai.data.model.UserRead
import com.pathsense.ai.data.remote.RetrofitClientFactory

sealed class AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>()
    data class Error(val message: String, val isUnauthorized: Boolean = false) : AuthResult<Nothing>()
}

class AuthRepository(
    private val preferences: SessionPreferences,
    private val clientFactory: RetrofitClientFactory
) {
    fun hasSavedSession(): Boolean = !preferences.accessToken.isNullOrBlank()

    fun isGuestMode(): Boolean = preferences.offlineGuestMode

    fun enableGuestMode() {
        preferences.offlineGuestMode = true
    }

    fun savedUserSummary(): UserRead? {
        val id = preferences.userId ?: return null
        val email = preferences.userEmail ?: return null
        val name = preferences.userDisplayName ?: return null
        return UserRead(
            id = id,
            email = email,
            displayName = name,
            isActive = true,
            createdAt = ""
        )
    }

    suspend fun checkHealth(): AuthResult<Boolean> {
        return try {
            val response = clientFactory.service().health()
            if (response.isSuccessful && response.body()?.status == "ok") {
                AuthResult.Success(true)
            } else {
                AuthResult.Error(RetrofitClientFactory.parseErrorMessage(response))
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun login(email: String, password: String): AuthResult<UserRead> {
        return try {
            val response = clientFactory.service().login(
                LoginRequest(email = email.trim(), password = password)
            )
            if (response.isSuccessful) {
                val body = response.body()
                    ?: return AuthResult.Error("Empty response from login endpoint")
                preferences.saveSession(
                    token = body.accessToken,
                    id = body.user.id,
                    email = body.user.email,
                    displayName = body.user.displayName
                )
                AuthResult.Success(body.user)
            } else {
                AuthResult.Error(
                    RetrofitClientFactory.parseErrorMessage(response),
                    isUnauthorized = response.code() == 401
                )
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun registerAndLogin(
        email: String,
        displayName: String,
        password: String
    ): AuthResult<UserRead> {
        return try {
            val regResponse = clientFactory.service().register(
                RegisterRequest(
                    email = email.trim(),
                    displayName = displayName.trim(),
                    password = password
                )
            )
            if (!regResponse.isSuccessful) {
                return AuthResult.Error(RetrofitClientFactory.parseErrorMessage(regResponse))
            }
            login(email, password)
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun validateCurrentSession(): AuthResult<UserRead> {
        if (!hasSavedSession()) {
            return AuthResult.Error("No saved token", isUnauthorized = true)
        }
        return try {
            val response = clientFactory.service().getCurrentUser()
            if (response.isSuccessful) {
                val user = response.body() ?: return AuthResult.Error("Invalid user profile")
                preferences.userId = user.id
                preferences.userEmail = user.email
                preferences.userDisplayName = user.displayName
                AuthResult.Success(user)
            } else if (response.code() == 401) {
                preferences.clearSession()
                AuthResult.Error("Session expired. Please sign in again.", isUnauthorized = true)
            } else {
                AuthResult.Error(RetrofitClientFactory.parseErrorMessage(response))
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun fetchPreferences(): AuthResult<UserPreferenceRead> {
        return try {
            val response = clientFactory.service().getPreferences()
            if (response.isSuccessful) {
                val pref = response.body()
                    ?: return AuthResult.Error("Empty preferences response")
                preferences.updateConfig { current ->
                    current.copy(
                        voiceGuidanceEnabled = pref.voiceGuidanceEnabled,
                        nearbyRadiusMeters = pref.notificationRadiusM,
                        minSeverity = pref.minSeverity
                    )
                }
                AuthResult.Success(pref)
            } else {
                AuthResult.Error(
                    RetrofitClientFactory.parseErrorMessage(response),
                    isUnauthorized = response.code() == 401
                )
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun syncPreferences(): AuthResult<UserPreferenceRead> {
        val current = preferences.config.value
        return try {
            val response = clientFactory.service().updatePreferences(
                UserPreferenceUpdate(
                    accessibleMode = true,
                    voiceGuidanceEnabled = current.voiceGuidanceEnabled,
                    notificationRadiusM = current.nearbyRadiusMeters.coerceIn(50, 50_000),
                    minSeverity = current.minSeverity
                )
            )
            if (response.isSuccessful) {
                response.body()?.let { AuthResult.Success(it) }
                    ?: AuthResult.Error("Empty response")
            } else {
                AuthResult.Error(RetrofitClientFactory.parseErrorMessage(response))
            }
        } catch (e: Exception) {
            AuthResult.Error(friendlyNetworkError(e))
        }
    }

    suspend fun logout(): AuthResult<Unit> {
        return try {
            if (hasSavedSession()) {
                clientFactory.service().logout()
            }
            preferences.clearSession()
            AuthResult.Success(Unit)
        } catch (_: Exception) {
            preferences.clearSession()
            AuthResult.Success(Unit)
        }
    }

    private fun friendlyNetworkError(e: Exception): String {
        return "Cannot reach server at ${preferences.serverBaseUrl}: ${e.localizedMessage ?: "Connection failed"}"
    }
}
