package com.pathsense.ai.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pathsense.ai.PathSenseApp
import com.pathsense.ai.accessibility.TtsStatus
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.ai.PrioritizedAlert
import com.pathsense.ai.data.local.AccessibilityConfig
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.DetectionFrameResult
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.HazardCategoryRead
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.data.model.ModelState
import com.pathsense.ai.data.model.UserRead
import com.pathsense.ai.data.repository.AuthResult
import com.pathsense.ai.data.repository.HazardRepository
import com.pathsense.ai.location.AndroidGpsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AuthUiState(
    val isAuthenticated: Boolean = false,
    val isGuestMode: Boolean = false,
    val isLoading: Boolean = false,
    val currentUser: UserRead? = null,
    val serverHealthOk: Boolean? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class LiveDetectionUiState(
    val isDetecting: Boolean = false,
    val detections: List<DetectedHazard> = emptyList(),
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val inferenceMs: Double = 0.0,
    val activeAlertMessage: String = "Camera idle. Start detection when ready.",
    val activeAlertSeverity: HazardSeverity = HazardSeverity.LOW
)

data class NearbyUiState(
    val hazards: List<HazardRead> = emptyList(),
    val categories: List<HazardCategoryRead> = HazardRepository.DEFAULT_CATEGORIES,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val lastSyncedAtMs: Long? = null
)

data class ReportUiState(
    val isSubmitting: Boolean = false,
    val successMessage: String? = null,
    val errorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as PathSenseApp).container
    val preferences = container.preferences
    val detector = container.hazardDetector
    val gpsProvider = container.gpsProvider
    val ttsEngine = container.ttsEngine

    val config: StateFlow<AccessibilityConfig> = preferences.config
    val modelState: StateFlow<ModelState> = detector.modelState
    val gpsState: StateFlow<GpsState> = gpsProvider.gpsState
    val ttsStatus: StateFlow<TtsStatus> = ttsEngine.status
    val lastSpokenText: StateFlow<String?> = ttsEngine.lastSpokenText

    private val _authState = MutableStateFlow(
        AuthUiState(
            isAuthenticated = container.authRepository.hasSavedSession(),
            isGuestMode = container.authRepository.isGuestMode(),
            currentUser = container.authRepository.savedUserSummary()
        )
    )
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    private val _liveState = MutableStateFlow(LiveDetectionUiState())
    val liveState: StateFlow<LiveDetectionUiState> = _liveState.asStateFlow()

    private val _nearbyState = MutableStateFlow(NearbyUiState())
    val nearbyState: StateFlow<NearbyUiState> = _nearbyState.asStateFlow()

    private val _reportState = MutableStateFlow(ReportUiState())
    val reportState: StateFlow<ReportUiState> = _reportState.asStateFlow()

    private val _serverUrlInput = MutableStateFlow(preferences.serverBaseUrl)
    val serverUrlInput: StateFlow<String> = _serverUrlInput.asStateFlow()

    private val _settingsMessage = MutableStateFlow<String?>(null)
    val settingsMessage: StateFlow<String?> = _settingsMessage.asStateFlow()

    private var nearbyPollingJob: Job? = null
    private var lastNearbyPollLat: Double? = null
    private var lastNearbyPollLon: Double? = null
    private var lastNearbyPollMs: Long = 0L
    private var lastTelemetrySentMs: Long = 0L
    private val announcedNearbyIds = mutableSetOf<String>()

    init {
        val initialCfg = preferences.config.value
        ttsEngine.updateVoiceParameters(initialCfg.speechRate, initialCfg.speechPitch)

        if (container.authRepository.hasSavedSession()) {
            validateSavedSession()
        }
        loadCategories()
    }

    fun validateSavedSession() {
        viewModelScope.launch {
            when (val res = container.authRepository.validateCurrentSession()) {
                is AuthResult.Success -> {
                    _authState.update {
                        it.copy(
                            isAuthenticated = true,
                            isGuestMode = false,
                            currentUser = res.data,
                            serverHealthOk = true,
                            errorMessage = null
                        )
                    }
                    container.authRepository.fetchPreferences()
                    syncTtsParameters()
                }
                is AuthResult.Error -> {
                    if (res.isUnauthorized) {
                        _authState.update {
                            it.copy(
                                isAuthenticated = false,
                                currentUser = null,
                                errorMessage = res.message
                            )
                        }
                    }
                }
            }
        }
    }

    fun updateServerUrl(url: String) {
        preferences.serverBaseUrl = url
        _serverUrlInput.value = preferences.serverBaseUrl
    }

    fun testServerConnection() {
        viewModelScope.launch {
            _authState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            when (val res = container.authRepository.checkHealth()) {
                is AuthResult.Success -> {
                    val msg = "Backend reachable at ${preferences.serverBaseUrl}"
                    _authState.update { it.copy(isLoading = false, serverHealthOk = true, statusMessage = msg) }
                    announceUi(msg)
                }
                is AuthResult.Error -> {
                    _authState.update { it.copy(isLoading = false, serverHealthOk = false, errorMessage = res.message) }
                    announceUi(res.message)
                }
            }
        }
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            val msg = "Enter both email and password."
            _authState.update { it.copy(errorMessage = msg) }
            announceUi(msg)
            return
        }
        viewModelScope.launch {
            _authState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            when (val res = container.authRepository.login(email, password)) {
                is AuthResult.Success -> {
                    _authState.update {
                        it.copy(
                            isAuthenticated = true,
                            isGuestMode = false,
                            isLoading = false,
                            currentUser = res.data,
                            serverHealthOk = true,
                            errorMessage = null,
                            statusMessage = "Signed in as ${res.data.displayName}"
                        )
                    }
                    container.authRepository.fetchPreferences()
                    syncTtsParameters()
                    loadCategories()
                    speakUrgent("Signed in as ${res.data.displayName}.")
                }
                is AuthResult.Error -> {
                    _authState.update { it.copy(isLoading = false, errorMessage = res.message) }
                    speakUrgent(res.message)
                }
            }
        }
    }

    fun register(email: String, displayName: String, password: String) {
        if (email.isBlank() || displayName.isBlank()) {
            val msg = "Enter your name and email address."
            _authState.update { it.copy(errorMessage = msg) }
            announceUi(msg)
            return
        }
        if (password.length < 10) {
            val msg = "Password must be at least 10 characters to match backend policy."
            _authState.update { it.copy(errorMessage = msg) }
            announceUi(msg)
            return
        }
        viewModelScope.launch {
            _authState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            when (val res = container.authRepository.registerAndLogin(email, displayName, password)) {
                is AuthResult.Success -> {
                    _authState.update {
                        it.copy(
                            isAuthenticated = true,
                            isGuestMode = false,
                            isLoading = false,
                            currentUser = res.data,
                            serverHealthOk = true,
                            errorMessage = null,
                            statusMessage = "Account created for ${res.data.displayName}"
                        )
                    }
                    loadCategories()
                    speakUrgent("Account created. Welcome, ${res.data.displayName}.")
                }
                is AuthResult.Error -> {
                    _authState.update { it.copy(isLoading = false, errorMessage = res.message) }
                    speakUrgent(res.message)
                }
            }
        }
    }

    fun continueOfflineGuest() {
        container.authRepository.enableGuestMode()
        _authState.update {
            it.copy(
                isGuestMode = true,
                errorMessage = null,
                statusMessage = "Offline mode active. Camera AI, GPS, and audio alerts are ready."
            )
        }
        speakUrgent("Offline mode active. Camera detection and voice alerts are ready.")
    }

    fun exitGuestToSignIn() {
        preferences.offlineGuestMode = false
        _authState.update { it.copy(isGuestMode = false, errorMessage = null, statusMessage = null) }
    }

    fun logout() {
        viewModelScope.launch {
            stopDetectionSession()
            container.authRepository.logout()
            _authState.update {
                AuthUiState(
                    isAuthenticated = false,
                    isGuestMode = false,
                    currentUser = null,
                    statusMessage = "Signed out."
                )
            }
            speakUrgent("Signed out.")
        }
    }

    fun startGpsIfPermitted() {
        gpsProvider.start()
        startNearbyPolling()
    }

    fun startDetectionSession() {
        container.alertPrioritizer.reset()
        announcedNearbyIds.clear()
        gpsProvider.start()
        startNearbyPolling()

        val initialMsg = when (val m = modelState.value) {
            is ModelState.Loaded -> "Detection started using ${m.sourceLabel}. Scanning sidewalk ahead."
            is ModelState.Missing -> m.reason
            is ModelState.Error -> m.message
            ModelState.Uninitialized -> "Initializing ONNX hazard detector."
        }
        _liveState.update {
            it.copy(
                isDetecting = true,
                activeAlertMessage = initialMsg,
                activeAlertSeverity = HazardSeverity.LOW
            )
        }
        speakUrgent(initialMsg)
    }

    fun stopDetectionSession() {
        _liveState.update {
            it.copy(
                isDetecting = false,
                detections = emptyList(),
                activeAlertMessage = "Detection paused."
            )
        }
        ttsEngine.stop()
    }

    fun onDetectionFrame(result: DetectionFrameResult?) {
        if (result == null) {
            val state = modelState.value
            if (state is ModelState.Missing || state is ModelState.Error) {
                val msg = if (state is ModelState.Missing) state.reason else (state as ModelState.Error).message
                _liveState.update {
                    it.copy(
                        detections = emptyList(),
                        activeAlertMessage = msg,
                        activeAlertSeverity = HazardSeverity.LOW
                    )
                }
            }
            return
        }

        val ranked = container.alertPrioritizer.rank(result.objects)
        val cfg = preferences.config.value
        val alert: PrioritizedAlert? = container.alertPrioritizer.selectNextAlert(
            hazards = ranked,
            nowMs = System.currentTimeMillis(),
            baseCooldownMs = cfg.alertCooldownSeconds * 1000L
        )

        if (alert != null) {
            ttsEngine.speakHazardAlert(
                text = alert.message,
                urgent = alert.interruptCurrent,
                voiceEnabled = cfg.voiceGuidanceEnabled
            )
            if (alert.triggerUrgentVibration) {
                container.hapticManager.pulseUrgent(cfg.vibrationEnabled)
            } else {
                container.hapticManager.pulseGentle(cfg.vibrationEnabled)
            }
        }

        val topHazard = ranked.firstOrNull()
        val displayMsg = when {
            alert != null -> alert.message
            topHazard != null -> HazardSpeechFormatter.formatDetectionAlert(topHazard)
            else -> "Path clear ahead."
        }

        _liveState.update {
            it.copy(
                detections = ranked,
                sourceWidth = result.image.width,
                sourceHeight = result.image.height,
                inferenceMs = result.inferenceMs,
                activeAlertMessage = displayMsg,
                activeAlertSeverity = topHazard?.severity ?: HazardSeverity.LOW
            )
        }

        if (cfg.shareAiTelemetry && ranked.isNotEmpty()) {
            maybeSendAiTelemetry(ranked)
        }
    }

    private fun maybeSendAiTelemetry(detections: List<DetectedHazard>) {
        val now = System.currentTimeMillis()
        if (now - lastTelemetrySentMs < 5_000L) return
        val gps = gpsState.value
        if (!gps.hasFix || preferences.accessToken.isNullOrBlank()) return
        lastTelemetrySentMs = now
        viewModelScope.launch(Dispatchers.IO) {
            container.hazardRepository.recordAiDetections(detections, gps)
        }
    }

    fun refreshNearbyHazards(announceSummary: Boolean = false) {
        val gps = gpsState.value
        if (!gps.hasFix) {
            _nearbyState.update {
                it.copy(errorMessage = "Waiting for GPS lock before querying nearby hazards.")
            }
            if (announceSummary) {
                speakUrgent("Waiting for GPS location.")
            }
            return
        }
        val lat = gps.latitude!!
        val lon = gps.longitude!!
        val cfg = preferences.config.value

        viewModelScope.launch {
            _nearbyState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = container.hazardRepository.fetchNearbyHazards(
                latitude = lat,
                longitude = lon,
                radiusMeters = cfg.nearbyRadiusMeters,
                minSeverity = cfg.minSeverity
            )
            result.fold(
                onSuccess = { hazards ->
                    lastNearbyPollLat = lat
                    lastNearbyPollLon = lon
                    lastNearbyPollMs = System.currentTimeMillis()
                    _nearbyState.update {
                        it.copy(
                            hazards = hazards,
                            isLoading = false,
                            errorMessage = null,
                            lastSyncedAtMs = lastNearbyPollMs
                        )
                    }
                    if (announceSummary) {
                        readNearbyHazardsAloud(hazards)
                    } else if (_liveState.value.isDetecting) {
                        announceNewlyApproachedHazard(hazards)
                    }
                },
                onFailure = { err ->
                    _nearbyState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.localizedMessage ?: "Failed to load nearby hazards"
                        )
                    }
                    if (announceSummary) {
                        speakUrgent("Could not load nearby hazards from backend.")
                    }
                }
            )
        }
    }

    private fun announceNewlyApproachedHazard(hazards: List<HazardRead>) {
        val closeHigh = hazards.firstOrNull { hazard ->
            val dist = hazard.distanceM ?: Double.MAX_VALUE
            dist <= 50.0 &&
                HazardSeverity.fromWire(hazard.severity).rank >= HazardSeverity.HIGH.rank &&
                hazard.id !in announcedNearbyIds
        } ?: return
        announcedNearbyIds.add(closeHigh.id)
        val msg = HazardSpeechFormatter.formatNearbyHazardAlert(closeHigh)
        ttsEngine.speakHazardAlert(
            text = msg,
            urgent = false,
            voiceEnabled = preferences.config.value.voiceGuidanceEnabled
        )
    }

    fun readNearbyHazardsAloud(hazards: List<HazardRead> = _nearbyState.value.hazards) {
        if (hazards.isEmpty()) {
            speakUrgent("No community hazards reported within ${preferences.config.value.nearbyRadiusMeters} meters.")
            return
        }
        val topThree = hazards.take(3).joinToString(" ") {
            HazardSpeechFormatter.formatNearbyHazardAlert(it)
        }
        speakUrgent("${hazards.size} nearby hazards found. $topThree")
    }

    fun submitCommunityReport(
        categorySlug: String,
        description: String,
        severity: String,
        direction: String?,
        distanceCategory: String?
    ) {
        val gps = gpsState.value
        if (!gps.hasFix) {
            val msg = "GPS fix required before submitting a location report."
            _reportState.update { it.copy(errorMessage = msg) }
            speakUrgent(msg)
            return
        }
        if (description.trim().length < 5) {
            val msg = "Please enter at least 5 characters describing the hazard."
            _reportState.update { it.copy(errorMessage = msg) }
            speakUrgent(msg)
            return
        }
        if (preferences.accessToken.isNullOrBlank()) {
            val msg = "Please sign in to submit community hazard reports."
            _reportState.update { it.copy(errorMessage = msg) }
            speakUrgent(msg)
            return
        }

        viewModelScope.launch {
            _reportState.update { it.copy(isSubmitting = true, errorMessage = null, successMessage = null) }
            val result = container.hazardRepository.submitCommunityReport(
                category = categorySlug,
                description = description,
                latitude = gps.latitude!!,
                longitude = gps.longitude!!,
                severity = severity,
                direction = direction,
                distanceCategory = distanceCategory
            )
            result.fold(
                onSuccess = { submission ->
                    val dupCount = submission.possibleDuplicateIds.size
                    val msg = if (dupCount > 0) {
                        "Report submitted. $dupCount similar report nearby flagged for review."
                    } else {
                        "Hazard report submitted to PathSense backend."
                    }
                    _reportState.update { it.copy(isSubmitting = false, successMessage = msg) }
                    speakUrgent(msg)
                    refreshNearbyHazards(announceSummary = false)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Failed to submit report"
                    _reportState.update { it.copy(isSubmitting = false, errorMessage = msg) }
                    speakUrgent(msg)
                }
            )
        }
    }

    fun verifyHazard(hazardId: String, vote: String) {
        if (preferences.accessToken.isNullOrBlank()) {
            val msg = "Sign in to verify or resolve hazards."
            _nearbyState.update { it.copy(errorMessage = msg) }
            speakUrgent(msg)
            return
        }
        viewModelScope.launch {
            val result = container.hazardRepository.verifyHazard(hazardId, vote)
            result.fold(
                onSuccess = {
                    speakUrgent("Hazard marked as $vote.")
                    refreshNearbyHazards(announceSummary = false)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Verification failed"
                    _nearbyState.update { it.copy(errorMessage = msg) }
                    speakUrgent(msg)
                }
            )
        }
    }

    fun clearReportMessages() {
        _reportState.update { it.copy(successMessage = null, errorMessage = null) }
    }

    fun importOnnxModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = container.modelManager.importOnnxModel(uri)
            result.fold(
                onSuccess = { name ->
                    detector.loadModel(useNnapi = preferences.config.value.useNnapi)
                    val msg = when (val st = detector.modelState.value) {
                        is ModelState.Loaded -> "Loaded ONNX model $name (${st.classNames.size} classes, ${st.inputSize}px)."
                        is ModelState.Error -> st.message
                        else -> "Imported $name."
                    }
                    _settingsMessage.value = msg
                    speakUrgent(msg)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Could not import ONNX model"
                    _settingsMessage.value = msg
                    speakUrgent(msg)
                }
            )
        }
    }

    fun clearImportedModel() {
        viewModelScope.launch(Dispatchers.IO) {
            container.modelManager.clearImportedModel()
            detector.loadModel(useNnapi = preferences.config.value.useNnapi)
            val msg = "Cleared imported ONNX model."
            _settingsMessage.value = msg
            speakUrgent(msg)
        }
    }

    fun updateAccessibilityConfig(
        syncBackend: Boolean = false,
        transform: (AccessibilityConfig) -> AccessibilityConfig
    ) {
        val oldNnapi = preferences.config.value.useNnapi
        preferences.updateConfig(transform)
        val next = preferences.config.value
        syncTtsParameters()
        if (next.useNnapi != oldNnapi) {
            viewModelScope.launch(Dispatchers.IO) {
                detector.loadModel(useNnapi = next.useNnapi)
            }
        }
        if (syncBackend && container.authRepository.hasSavedSession()) {
            viewModelScope.launch {
                container.authRepository.syncPreferences()
            }
        }
    }

    fun testVoiceAndVibration() {
        val cfg = preferences.config.value
        ttsEngine.speakHazardAlert(
            text = "PathSense voice and haptic check. Pothole detected ahead.",
            urgent = true,
            voiceEnabled = true
        )
        container.hapticManager.pulseUrgent(cfg.vibrationEnabled)
    }

    fun repeatLastAlert() {
        ttsEngine.repeatLastAlert(voiceEnabled = preferences.config.value.voiceGuidanceEnabled)
    }

    fun speakUrgent(text: String) {
        ttsEngine.speakHazardAlert(
            text = text,
            urgent = true,
            voiceEnabled = preferences.config.value.voiceGuidanceEnabled
        )
    }

    private fun announceUi(text: String) {
        val cfg = preferences.config.value
        ttsEngine.speakUiAnnouncement(
            text = text,
            voiceEnabled = cfg.voiceGuidanceEnabled,
            coordinateWithTalkBack = cfg.coordinateWithTalkBack
        )
    }

    private fun syncTtsParameters() {
        val cfg = preferences.config.value
        ttsEngine.updateVoiceParameters(cfg.speechRate, cfg.speechPitch)
    }

    private fun loadCategories() {
        viewModelScope.launch {
            container.hazardRepository.getCategories().onSuccess { cats ->
                _nearbyState.update { it.copy(categories = cats) }
            }
        }
    }

    private fun startNearbyPolling() {
        if (nearbyPollingJob?.isActive == true) return
        nearbyPollingJob = viewModelScope.launch {
            while (isActive) {
                val gps = gpsState.value
                if (gps.hasFix) {
                    val lat = gps.latitude!!
                    val lon = gps.longitude!!
                    val movedMeters = if (lastNearbyPollLat != null && lastNearbyPollLon != null) {
                        AndroidGpsProvider.distanceMeters(lastNearbyPollLat!!, lastNearbyPollLon!!, lat, lon)
                    } else {
                        Float.MAX_VALUE
                    }
                    val elapsedMs = System.currentTimeMillis() - lastNearbyPollMs
                    if (movedMeters >= 20f || elapsedMs >= 20_000L) {
                        refreshNearbyHazards(announceSummary = false)
                    }
                }
                delay(5_000L)
            }
        }
    }

    override fun onCleared() {
        gpsProvider.stop()
        ttsEngine.shutdown()
        detector.close()
    }
}
