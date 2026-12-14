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
import com.pathsense.ai.navigation.DestinationWaypoint
import com.pathsense.ai.navigation.RouteGuidanceState
import com.pathsense.ai.navigation.RouteNavigationEngine
import com.pathsense.ai.ui.navigation.Routes
import com.pathsense.ai.voice.DialogueOutcome
import com.pathsense.ai.voice.DialogueState
import com.pathsense.ai.voice.OfflineSpeechCapability
import com.pathsense.ai.voice.VoiceIntent
import com.pathsense.ai.voice.VoiceListeningState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val selectedCategoryFilter: String? = null,
    val currentIndex: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val lastSyncedAtMs: Long? = null
)

data class ReportUiState(
    val isSubmitting: Boolean = false,
    val prefilledCategory: String = "pothole",
    val prefilledDescription: String = "",
    val successMessage: String? = null,
    val errorMessage: String? = null
)

sealed class VoiceNavigationEvent {
    data class NavigateTo(val route: String) : VoiceNavigationEvent()
    data object GoHome : VoiceNavigationEvent()
    data object PopBack : VoiceNavigationEvent()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as PathSenseApp).container
    val preferences = container.preferences
    val detector = container.hazardDetector
    val gpsProvider = container.gpsProvider
    val ttsEngine = container.ttsEngine
    val voiceRecognitionManager = container.voiceRecognitionManager

    val config: StateFlow<AccessibilityConfig> = preferences.config
    val modelState: StateFlow<ModelState> = detector.modelState
    val gpsState: StateFlow<GpsState> = gpsProvider.gpsState
    val ttsStatus: StateFlow<TtsStatus> = ttsEngine.status
    val lastSpokenText: StateFlow<String?> = ttsEngine.lastSpokenText
    val availableLanguageTags: StateFlow<List<String>> = ttsEngine.availableLanguageTags
    val voiceListeningState: StateFlow<VoiceListeningState> = voiceRecognitionManager.listeningState
    val offlineSpeechCapability: StateFlow<OfflineSpeechCapability> =
        voiceRecognitionManager.offlineCapability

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

    private val _routeState = MutableStateFlow(RouteGuidanceState())
    val routeState: StateFlow<RouteGuidanceState> = _routeState.asStateFlow()

    private val _serverUrlInput = MutableStateFlow(preferences.serverBaseUrl)
    val serverUrlInput: StateFlow<String> = _serverUrlInput.asStateFlow()

    private val _settingsMessage = MutableStateFlow<String?>(null)
    val settingsMessage: StateFlow<String?> = _settingsMessage.asStateFlow()

    private val _voicePromptBanner = MutableStateFlow<String?>(null)
    val voicePromptBanner: StateFlow<String?> = _voicePromptBanner.asStateFlow()

    private val _dialogueState = MutableStateFlow<DialogueState>(DialogueState.Idle)
    val dialogueState: StateFlow<DialogueState> = _dialogueState.asStateFlow()

    private val _currentRoute = MutableStateFlow(Routes.HOME)
    val currentRoute: StateFlow<String> = _currentRoute.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<VoiceNavigationEvent>(extraBufferCapacity = 8)
    val navigationEvents: SharedFlow<VoiceNavigationEvent> = _navigationEvents.asSharedFlow()

    private var nearbyPollingJob: Job? = null
    private var lastNearbyPollLat: Double? = null
    private var lastNearbyPollLon: Double? = null
    private var lastNearbyPollMs: Long = 0L
    private var lastTelemetrySentMs: Long = 0L
    private val announcedNearbyIds = mutableSetOf<String>()

    private var activeRouteDestination: DestinationWaypoint? = null
    private var isRouteActive: Boolean = false
    private var lastSpokenRouteInstruction: String? = null
    private var lastRouteInstructionDistance: Double? = null
    private val announcedRouteHazardIds = mutableSetOf<String>()

    private var welcomeSpoken = false
    private var pendingAutoListenUtteranceId: String? = null
    private var autoListenTimeoutJob: Job? = null

    init {
        syncTtsParameters()

        if (container.authRepository.hasSavedSession()) {
            validateSavedSession()
        }
        loadCategories()
        observeVoiceAndNavigationFeeds()
    }

    private fun observeVoiceAndNavigationFeeds() {
        viewModelScope.launch {
            ttsStatus.collect { status ->
                if (status == TtsStatus.READY && !welcomeSpoken) {
                    welcomeSpoken = true
                    val cfg = preferences.config.value
                    if (cfg.voiceGuidanceEnabled && cfg.voiceNavigationHintsEnabled) {
                        val suffix = if (_authState.value.isAuthenticated || _authState.value.isGuestMode) {
                            "Say Help me at any time for voice commands."
                        } else {
                            "Sign in, create an account, or say Continue offline."
                        }
                        ttsEngine.speakInstruction(
                            text = "Welcome to PathSense AI. $suffix",
                            voiceEnabled = true,
                            flush = false
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            ttsEngine.utteranceCompleted.collect { completedId ->
                if (pendingAutoListenUtteranceId == completedId) {
                    pendingAutoListenUtteranceId = null
                    autoListenTimeoutJob?.cancel()
                    startVoiceListeningInternal()
                }
            }
        }

        viewModelScope.launch {
            voiceRecognitionManager.transcripts.collect { transcript ->
                handleVoiceTranscript(transcript)
            }
        }

        viewModelScope.launch {
            voiceRecognitionManager.listeningState.collect { st ->
                if (st is VoiceListeningState.Error) {
                    _voicePromptBanner.value = st.spokenMessage
                    speakInstruction(st.spokenMessage)
                }
            }
        }

        viewModelScope.launch {
            gpsState.collect { gps ->
                recomputeRouteGuidance(gps, container.compassProvider.headingDegrees.value, _nearbyState.value.hazards)
            }
        }

        viewModelScope.launch {
            container.compassProvider.headingDegrees.collect { heading ->
                recomputeRouteGuidance(gpsState.value, heading, _nearbyState.value.hazards)
            }
        }
    }

    fun onRouteChanged(route: String) {
        _currentRoute.value = route
        val cfg = preferences.config.value
        if (cfg.voiceNavigationHintsEnabled && welcomeSpoken) {
            val arrival = routeArrivalInstruction(route)
            ttsEngine.speakInstruction(arrival, voiceEnabled = cfg.voiceGuidanceEnabled, flush = false)
        }
    }

    fun startVoiceCommand() {
        pendingAutoListenUtteranceId = null
        autoListenTimeoutJob?.cancel()
        if (!voiceRecognitionManager.hasMicrophonePermission()) {
            val msg = "Microphone permission is required for voice commands."
            _voicePromptBanner.value = msg
            speakInstruction(msg)
            return
        }
        ttsEngine.stop()
        container.hapticManager.pulseGentle(preferences.config.value.vibrationEnabled)
        startVoiceListeningInternal()
    }

    fun stopVoiceCommand() {
        pendingAutoListenUtteranceId = null
        autoListenTimeoutJob?.cancel()
        voiceRecognitionManager.stopListening()
    }

    fun onMicrophonePermissionResult(granted: Boolean) {
        if (granted) {
            val msg = "Microphone permission granted. Tap Speak Command to give a voice command."
            _voicePromptBanner.value = msg
            speakInstruction(msg)
            startVoiceCommand()
        } else {
            val msg = "Microphone permission denied. You can still operate every screen using TalkBack and buttons."
            _voicePromptBanner.value = msg
            speakInstruction(msg)
        }
    }

    private fun startVoiceListeningInternal() {
        val cfg = preferences.config.value
        voiceRecognitionManager.startListening(
            languageTag = cfg.speechLanguageTag,
            preferOffline = cfg.preferOfflineSpeech
        )
    }

    fun handleVoiceTranscript(transcript: String) {
        val outcome = container.voiceDialogueManager.handleUtterance(transcript)
        _dialogueState.value = container.voiceDialogueManager.state

        when (outcome) {
            is DialogueOutcome.PromptUser -> {
                _voicePromptBanner.value = outcome.spokenPrompt
                val uttId = ttsEngine.speakInstruction(
                    text = outcome.spokenPrompt,
                    voiceEnabled = preferences.config.value.voiceGuidanceEnabled,
                    flush = true
                )
                if (outcome.listenAfterSpeech) {
                    scheduleAutoListenAfterSpeech(uttId)
                }
            }

            is DialogueOutcome.SubmitReport -> {
                _reportState.update {
                    it.copy(
                        prefilledCategory = outcome.categorySlug,
                        prefilledDescription = outcome.description
                    )
                }
                submitCommunityReport(
                    categorySlug = outcome.categorySlug,
                    description = outcome.description,
                    severity = outcome.severity,
                    direction = "center",
                    distanceCategory = "near",
                    spokenSuccessOverride = "Your report has been submitted."
                )
            }

            is DialogueOutcome.StartNavigation -> {
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.ROUTE))
                startRouteNavigation(outcome.destinationQuery)
            }

            DialogueOutcome.ExecuteEmergencyGuidance -> {
                announceEmergencyGuidance()
            }

            is DialogueOutcome.Cancelled -> {
                _voicePromptBanner.value = outcome.spokenMessage
                speakInstruction(outcome.spokenMessage)
            }

            is DialogueOutcome.DelegateIntent -> {
                executeVoiceIntent(outcome.intent, transcript)
            }
        }
    }

    private fun scheduleAutoListenAfterSpeech(utteranceId: String?) {
        autoListenTimeoutJob?.cancel()
        if (utteranceId == null || ttsStatus.value != TtsStatus.READY) {
            autoListenTimeoutJob = viewModelScope.launch {
                delay(400L)
                startVoiceListeningInternal()
            }
            return
        }
        pendingAutoListenUtteranceId = utteranceId
        autoListenTimeoutJob = viewModelScope.launch {
            delay(5_500L)
            if (pendingAutoListenUtteranceId == utteranceId) {
                pendingAutoListenUtteranceId = null
                startVoiceListeningInternal()
            }
        }
    }

    private fun executeVoiceIntent(intent: VoiceIntent, rawTranscript: String) {
        val signedInOrGuest = _authState.value.isAuthenticated || _authState.value.isGuestMode

        when (intent) {
            VoiceIntent.NavigateHome -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline before opening Home.")
                } else {
                    _navigationEvents.tryEmit(VoiceNavigationEvent.GoHome)
                    speakInstruction("Opening home.")
                }
            }

            VoiceIntent.GoBack -> {
                if (_currentRoute.value == Routes.LIVE) {
                    stopDetectionSession()
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.PopBack)
                speakInstruction("Going back.")
            }

            is VoiceIntent.SearchNearbyHazards -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline first.")
                    return
                }
                _nearbyState.update {
                    it.copy(
                        selectedCategoryFilter = intent.categoryFilter,
                        currentIndex = 0
                    )
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.NEARBY))
                val searchAnnouncement = if (intent.categoryFilter != null) {
                    "Searching for nearby ${HazardSpeechFormatter.formatReadableClass(intent.categoryFilter).lowercase()} hazards."
                } else {
                    "Searching for nearby hazards."
                }
                _voicePromptBanner.value = searchAnnouncement
                speakInstruction(searchAnnouncement)
                refreshNearbyHazards(announceSummary = true, categoryFilter = intent.categoryFilter)
            }

            VoiceIntent.NextHazard -> {
                if (_currentRoute.value != Routes.NEARBY) {
                    _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.NEARBY))
                }
                announceNextNearbyHazard()
            }

            VoiceIntent.RepeatLastAlert -> {
                if (_currentRoute.value == Routes.NEARBY && _nearbyState.value.hazards.isNotEmpty()) {
                    announceCurrentNearbyHazard()
                } else {
                    repeatLastAlert()
                }
            }

            VoiceIntent.RepeatInstructions -> {
                val fallback = routeArrivalInstruction(_currentRoute.value)
                ttsEngine.repeatInstructions(
                    voiceEnabled = preferences.config.value.voiceGuidanceEnabled,
                    fallbackInstruction = fallback
                )
            }

            is VoiceIntent.StartHazardReport -> {
                if (!signedInOrGuest) {
                    speakInstruction("Please sign in first to submit a community hazard report.")
                    return
                }
                if (_authState.value.isGuestMode && preferences.accessToken.isNullOrBlank()) {
                    val msg = "You are in offline guest mode. Sign in with an account to submit community reports to the server."
                    _voicePromptBanner.value = msg
                    speakInstruction(msg)
                    return
                }
                if (!gpsState.value.hasFix) {
                    gpsProvider.start()
                    val msg = "Waiting for real GPS coordinates before reporting. Please wait for GPS lock and try again."
                    _voicePromptBanner.value = msg
                    speakInstruction(msg)
                    return
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.REPORT))
                val promptOutcome = container.voiceDialogueManager.startReportFlow(intent.categorySlug)
                _dialogueState.value = container.voiceDialogueManager.state
                if (promptOutcome is DialogueOutcome.PromptUser) {
                    _voicePromptBanner.value = promptOutcome.spokenPrompt
                    val uttId = ttsEngine.speakInstruction(
                        promptOutcome.spokenPrompt,
                        voiceEnabled = preferences.config.value.voiceGuidanceEnabled,
                        flush = true
                    )
                    if (promptOutcome.listenAfterSpeech) {
                        scheduleAutoListenAfterSpeech(uttId)
                    }
                }
            }

            is VoiceIntent.StartRouteNavigation -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline first.")
                    return
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.ROUTE))
                startRouteNavigation(intent.destinationQuery)
            }

            VoiceIntent.StopRouteNavigation -> {
                stopRouteNavigation()
            }

            VoiceIntent.AnnounceLocationAndRoute -> {
                announceLocationAndRouteStatus()
            }

            VoiceIntent.OpenLiveDetection -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline first.")
                    return
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.LIVE))
                speakInstruction("Opening live hazard detection.")
            }

            VoiceIntent.OpenProfile -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline to view your profile.")
                    return
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.PROFILE))
                announceUserProfile()
            }

            VoiceIntent.OpenSettings -> {
                if (!signedInOrGuest) {
                    speakInstruction("Sign in or say Continue offline to open settings.")
                    return
                }
                _navigationEvents.tryEmit(VoiceNavigationEvent.NavigateTo(Routes.SETTINGS))
                speakInstruction("Opening accessibility settings.")
            }

            VoiceIntent.OpenLogin -> {
                exitGuestToSignIn()
                speakInstruction("Opening sign in screen.")
            }

            VoiceIntent.ContinueOffline -> {
                if (!_authState.value.isAuthenticated) {
                    continueOfflineGuest()
                } else {
                    speakInstruction("You are already signed in.")
                }
            }

            VoiceIntent.Help -> {
                val helpMsg = "You can say: Open home, Go back, Find nearby hazards, Are there any potholes nearby, Tell me about the next hazard, Report a pothole, Start navigation, Start detection, Open my profile, Open settings, Repeat instructions, or Emergency assistance."
                _voicePromptBanner.value = helpMsg
                speakInstruction(helpMsg)
            }

            VoiceIntent.RequestEmergencyAssistance -> {
                val outcome = container.voiceDialogueManager.startEmergencyFlow()
                _dialogueState.value = container.voiceDialogueManager.state
                if (outcome is DialogueOutcome.PromptUser) {
                    _voicePromptBanner.value = outcome.spokenPrompt
                    val uttId = ttsEngine.speakInstruction(
                        outcome.spokenPrompt,
                        voiceEnabled = preferences.config.value.voiceGuidanceEnabled,
                        flush = true
                    )
                    if (outcome.listenAfterSpeech) {
                        scheduleAutoListenAfterSpeech(uttId)
                    }
                }
            }

            VoiceIntent.ConfirmEmergencyAssistance -> {
                announceEmergencyGuidance()
            }

            is VoiceIntent.AdjustSpeechRate -> {
                updateAccessibilityConfig(syncBackend = false) { cfg ->
                    cfg.copy(speechRate = (cfg.speechRate + intent.delta).coerceIn(0.8f, 1.6f))
                }
                val rate = preferences.config.value.speechRate
                speakInstruction(String.format(Locale.US, "Speech speed set to %.2f times.", rate))
            }

            is VoiceIntent.AdjustSpeechVolume -> {
                updateAccessibilityConfig(syncBackend = false) { cfg ->
                    cfg.copy(speechVolume = (cfg.speechVolume + intent.delta).coerceIn(0.2f, 1.0f))
                }
                val pct = (preferences.config.value.speechVolume * 100).roundToInt()
                speakInstruction("Speech volume set to $pct percent.")
            }

            is VoiceIntent.SetVoiceGuidance -> {
                if (intent.enabled) {
                    updateAccessibilityConfig(syncBackend = true) { it.copy(voiceGuidanceEnabled = true) }
                    speakInstruction("Voice guidance enabled.")
                } else {
                    speakInstruction("Voice guidance muted.")
                    updateAccessibilityConfig(syncBackend = true) { it.copy(voiceGuidanceEnabled = false) }
                }
            }

            VoiceIntent.Affirmative,
            VoiceIntent.Negative,
            is VoiceIntent.FreeText -> {
                val msg = if (rawTranscript.isBlank()) {
                    "No command heard. Tap Speak Command and say Help me for options."
                } else {
                    "Command not recognized: $rawTranscript. Say Help me to hear supported commands."
                }
                _voicePromptBanner.value = msg
                speakInstruction(msg)
            }
        }
    }

    fun startRouteNavigation(destinationQuery: String? = null) {
        gpsProvider.start()
        container.compassProvider.start()
        startNearbyPolling()
        announcedRouteHazardIds.clear()
        lastSpokenRouteInstruction = null
        lastRouteInstructionDistance = null
        isRouteActive = true

        if (destinationQuery.isNullOrBlank()) {
            activeRouteDestination = null
            recomputeRouteGuidance(
                gpsState.value,
                container.compassProvider.headingDegrees.value,
                _nearbyState.value.hazards
            )
            val startMsg = "Navigation started in Guided Walk mode. ${RouteGuidanceState.SAFETY_DISCLAIMER}"
            _voicePromptBanner.value = startMsg
            speakInstruction(startMsg)
            return
        }

        viewModelScope.launch {
            speakInstruction("Navigation started. Looking up destination $destinationQuery.")
            val lookup = container.destinationLookupHelper.resolveDestination(destinationQuery)
            lookup.fold(
                onSuccess = { waypoint ->
                    activeRouteDestination = waypoint
                    recomputeRouteGuidance(
                        gpsState.value,
                        container.compassProvider.headingDegrees.value,
                        _nearbyState.value.hazards
                    )
                    val cur = _routeState.value
                    val msg = "Destination set to ${waypoint.label}. ${cur.currentInstruction} ${RouteGuidanceState.SAFETY_DISCLAIMER}"
                    _voicePromptBanner.value = msg
                    speakInstruction(msg)
                },
                onFailure = { err ->
                    activeRouteDestination = null
                    recomputeRouteGuidance(
                        gpsState.value,
                        container.compassProvider.headingDegrees.value,
                        _nearbyState.value.hazards
                    )
                    val msg = "${err.localizedMessage ?: "Destination lookup unavailable."} Switching to Guided Walk mode. ${RouteGuidanceState.SAFETY_DISCLAIMER}"
                    _voicePromptBanner.value = msg
                    speakInstruction(msg)
                }
            )
        }
    }

    fun stopRouteNavigation() {
        isRouteActive = false
        activeRouteDestination = null
        lastSpokenRouteInstruction = null
        lastRouteInstructionDistance = null
        container.compassProvider.stop()
        _routeState.value = RouteGuidanceState(
            isActive = false,
            gpsStatus = gpsState.value.status,
            gpsAccuracyMeters = gpsState.value.accuracyMeters
        )
        speakInstruction("Navigation stopped.")
    }

    fun repeatCurrentRouteInstruction() {
        val state = _routeState.value
        val msg = if (state.isActive) {
            state.currentInstruction
        } else {
            "Route navigation is not active. Tap Start Guided Walk or enter a destination."
        }
        speakInstruction(msg)
    }

    fun announceRouteHazards() {
        val hazards = _routeState.value.routeHazards
        val accuracy = gpsState.value.accuracyMeters
        if (hazards.isEmpty()) {
            speakInstruction("No reported hazards along your immediate route corridor. Stay alert and proceed carefully.")
        } else {
            val summary = hazards.take(3).joinToString(" ") {
                HazardSpeechFormatter.formatNearbyHazardAlert(it, accuracy)
            }
            speakInstruction("${hazards.size} hazards along your route. $summary")
        }
    }

    private fun recomputeRouteGuidance(
        gps: GpsState,
        compassHeading: Float?,
        nearbyHazards: List<HazardRead>
    ) {
        val computed = RouteNavigationEngine.evaluateRouteState(
            isActive = isRouteActive,
            destination = activeRouteDestination,
            gps = gps,
            compassHeadingDeg = compassHeading,
            nearbyHazards = nearbyHazards
        )
        _routeState.value = computed

        if (!isRouteActive || _currentRoute.value != Routes.ROUTE) return

        val dist = computed.distanceToNextMeters
        val movedEnough = dist == null || lastRouteInstructionDistance == null ||
            abs(lastRouteInstructionDistance!! - dist) >= 20.0
        val instructionChanged = computed.currentInstruction != lastSpokenRouteInstruction

        if (computed.arrived && instructionChanged) {
            lastSpokenRouteInstruction = computed.currentInstruction
            lastRouteInstructionDistance = dist
            speakInstruction(computed.currentInstruction)
        } else if (instructionChanged && movedEnough) {
            lastSpokenRouteInstruction = computed.currentInstruction
            lastRouteInstructionDistance = dist
            speakInstruction(computed.currentInstruction)
        }

        val urgentCorridorHazard = computed.routeHazards.firstOrNull { hazard ->
            val hDist = hazard.distanceM ?: Double.MAX_VALUE
            hDist <= 40.0 && hazard.id !in announcedRouteHazardIds
        }
        if (urgentCorridorHazard != null) {
            announcedRouteHazardIds.add(urgentCorridorHazard.id)
            val warning = "Route warning: ${HazardSpeechFormatter.formatNearbyHazardAlert(urgentCorridorHazard, gps.accuracyMeters)}"
            ttsEngine.speakHazardAlert(
                text = warning,
                urgent = true,
                voiceEnabled = preferences.config.value.voiceGuidanceEnabled
            )
            container.hapticManager.pulseUrgent(preferences.config.value.vibrationEnabled)
        }
    }

    fun announceLocationAndRouteStatus() {
        val gps = gpsState.value
        val gpsMsg = if (gps.hasFix) {
            String.format(
                Locale.US,
                "GPS locked at latitude %.4f, longitude %.4f, accuracy %d meters.",
                gps.latitude ?: 0.0,
                gps.longitude ?: 0.0,
                gps.accuracyMeters?.roundToInt() ?: 0
            )
        } else {
            "Location currently unavailable. Status: ${gps.status.name.lowercase().replace('_', ' ')}."
        }
        val routeMsg = if (_routeState.value.isActive) " ${_routeState.value.currentInstruction}" else ""
        speakInstruction(gpsMsg + routeMsg)
    }

    fun announceEmergencyGuidance() {
        val gps = gpsState.value
        val locText = if (gps.hasFix) {
            String.format(
                Locale.US,
                "Your current GPS coordinates are latitude %.5f, longitude %.5f.",
                gps.latitude ?: 0.0,
                gps.longitude ?: 0.0
            )
        } else {
            "GPS lock is currently unavailable."
        }
        val msg = "Emergency assistance confirmed. $locText Please call local emergency services if you need immediate physical help."
        _voicePromptBanner.value = msg
        container.hapticManager.pulseUrgent(preferences.config.value.vibrationEnabled)
        speakInstruction(msg)
    }

    fun announceUserProfile() {
        val auth = _authState.value
        val cfg = preferences.config.value
        val accountPart = when {
            auth.isAuthenticated && auth.currentUser != null ->
                "Signed in as ${auth.currentUser.displayName}, email ${auth.currentUser.email}."
            auth.isGuestMode ->
                "Offline guest mode active. Sign in to sync reports and preferences."
            else ->
                "Not signed in."
        }
        val prefPart = "Voice guidance is ${if (cfg.voiceGuidanceEnabled) "on" else "off"}, nearby alert radius ${cfg.nearbyRadiusMeters} meters, minimum severity ${cfg.minSeverity}."
        val full = "Your PathSense profile. $accountPart $prefPart"
        _voicePromptBanner.value = full
        speakInstruction(full)
    }

    private fun routeArrivalInstruction(route: String): String {
        return when (route) {
            Routes.AUTH -> "Sign in screen. Enter credentials, tap Continue Offline, or tap Speak Command."
            Routes.HOME -> "Home screen. Say Start detection, Find nearby hazards, Start navigation, Report a hazard, Open my profile, or Open settings."
            Routes.LIVE -> "Live camera hazard detection screen. Point rear camera along your path. Say Go back to stop."
            Routes.NEARBY -> "Nearby hazards screen. Say Tell me about the next hazard, Repeat, or Go back."
            Routes.ROUTE -> "Route navigation screen. Start Guided Walk or enter a destination. Say Next instruction or Stop navigation."
            Routes.REPORT -> "Report hazard screen. Choose category and description or use Speak Command."
            Routes.PROFILE -> "My profile screen. Reviewing your account and accessibility summary."
            Routes.SETTINGS -> "Accessibility settings screen. Adjust speech speed, volume, language, contrast, or import ONNX model."
            else -> "PathSense AI."
        }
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
            stopRouteNavigation()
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
            baseCooldownMs = cfg.alertCooldownSeconds * 1000L,
            useAdvisoryWording = true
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
            topHazard != null -> HazardSpeechFormatter.formatAdvisoryDetectionAlert(topHazard)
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

    fun refreshNearbyHazards(
        announceSummary: Boolean = false,
        categoryFilter: String? = _nearbyState.value.selectedCategoryFilter
    ) {
        val gps = gpsState.value
        if (!gps.hasFix) {
            val waitMsg = when (gps.status) {
                com.pathsense.ai.data.model.GpsStatus.PERMISSION_REQUIRED ->
                    "Location permission is denied. Enable GPS permission to search nearby hazards."
                com.pathsense.ai.data.model.GpsStatus.DISABLED ->
                    "GPS is disabled. Turn on location services to search nearby hazards."
                else -> "Waiting for GPS lock before querying nearby hazards."
            }
            _nearbyState.update { it.copy(errorMessage = waitMsg) }
            if (announceSummary) {
                speakUrgent(waitMsg)
            }
            return
        }
        val lat = gps.latitude!!
        val lon = gps.longitude!!
        val cfg = preferences.config.value

        viewModelScope.launch {
            _nearbyState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    selectedCategoryFilter = categoryFilter
                )
            }
            val result = container.hazardRepository.fetchNearbyHazards(
                latitude = lat,
                longitude = lon,
                radiusMeters = cfg.nearbyRadiusMeters,
                minSeverity = cfg.minSeverity
            )
            result.fold(
                onSuccess = { allHazards ->
                    lastNearbyPollLat = lat
                    lastNearbyPollLon = lon
                    lastNearbyPollMs = System.currentTimeMillis()
                    val filtered = if (categoryFilter.isNullOrBlank()) {
                        allHazards
                    } else {
                        allHazards.filter { it.category.equals(categoryFilter, ignoreCase = true) }
                    }
                    _nearbyState.update {
                        it.copy(
                            hazards = filtered,
                            currentIndex = 0,
                            isLoading = false,
                            errorMessage = null,
                            lastSyncedAtMs = lastNearbyPollMs
                        )
                    }
                    recomputeRouteGuidance(
                        gps,
                        container.compassProvider.headingDegrees.value,
                        allHazards
                    )
                    if (announceSummary) {
                        readNearbyHazardsAloud(filtered, categoryFilter)
                    } else if (_liveState.value.isDetecting) {
                        announceNewlyApproachedHazard(allHazards)
                    }
                },
                onFailure = { err ->
                    val errMsg = err.localizedMessage ?: "Network unavailable. Could not load nearby hazards from backend."
                    _nearbyState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = errMsg
                        )
                    }
                    if (announceSummary) {
                        speakUrgent("Could not reach the server to load nearby hazards. Offline navigation and camera detection remain available.")
                    }
                }
            )
        }
    }

    fun clearNearbyCategoryFilter() {
        _nearbyState.update { it.copy(selectedCategoryFilter = null) }
        refreshNearbyHazards(announceSummary = false, categoryFilter = null)
    }

    fun announceCurrentNearbyHazard() {
        val list = _nearbyState.value.hazards
        if (list.isEmpty()) {
            speakInstruction("No nearby hazards loaded.")
            return
        }
        val idx = _nearbyState.value.currentIndex.coerceIn(0, list.lastIndex)
        val hazard = list[idx]
        val text = "Hazard ${idx + 1} of ${list.size}. " +
            HazardSpeechFormatter.formatNearbyHazardAlert(hazard, gpsState.value.accuracyMeters)
        _voicePromptBanner.value = text
        speakInstruction(text)
    }

    fun announceNextNearbyHazard() {
        val list = _nearbyState.value.hazards
        if (list.isEmpty()) {
            speakInstruction("No nearby hazards found. Try saying Find nearby hazards.")
            return
        }
        val nextIdx = (_nearbyState.value.currentIndex + 1) % list.size
        _nearbyState.update { it.copy(currentIndex = nextIdx) }
        val prefix = if (nextIdx == 0 && list.size > 1) "Wrapped to first hazard. " else ""
        val hazard = list[nextIdx]
        val text = prefix + "Hazard ${nextIdx + 1} of ${list.size}. " +
            HazardSpeechFormatter.formatNearbyHazardAlert(hazard, gpsState.value.accuracyMeters)
        _voicePromptBanner.value = text
        speakInstruction(text)
    }

    private fun announceNewlyApproachedHazard(hazards: List<HazardRead>) {
        val closeHigh = hazards.firstOrNull { hazard ->
            val dist = hazard.distanceM ?: Double.MAX_VALUE
            dist <= 50.0 &&
                HazardSeverity.fromWire(hazard.severity).rank >= HazardSeverity.HIGH.rank &&
                hazard.id !in announcedNearbyIds
        } ?: return
        announcedNearbyIds.add(closeHigh.id)
        val msg = HazardSpeechFormatter.formatNearbyHazardAlert(closeHigh, gpsState.value.accuracyMeters)
        ttsEngine.speakHazardAlert(
            text = msg,
            urgent = false,
            voiceEnabled = preferences.config.value.voiceGuidanceEnabled
        )
    }

    fun readNearbyHazardsAloud(
        hazards: List<HazardRead> = _nearbyState.value.hazards,
        categoryFilter: String? = _nearbyState.value.selectedCategoryFilter
    ) {
        val accuracy = gpsState.value.accuracyMeters
        if (hazards.isEmpty()) {
            val catLabel = categoryFilter?.let { HazardSpeechFormatter.formatReadableClass(it).lowercase() }
            val msg = if (catLabel != null) {
                "No $catLabel hazards reported within ${preferences.config.value.nearbyRadiusMeters} meters."
            } else {
                "No community hazards reported within ${preferences.config.value.nearbyRadiusMeters} meters."
            }
            _voicePromptBanner.value = msg
            speakInstruction(msg)
            return
        }
        val countWord = if (hazards.size == 1) "One hazard" else "${hazards.size} hazards"
        val top = hazards.take(2).joinToString(" ") {
            HazardSpeechFormatter.formatNearbyHazardAlert(it, accuracy)
        }
        val msg = "$countWord detected nearby. $top Say Tell me about the next hazard for more."
        _voicePromptBanner.value = msg
        speakInstruction(msg)
    }

    fun submitCommunityReport(
        categorySlug: String,
        description: String,
        severity: String,
        direction: String?,
        distanceCategory: String?,
        spokenSuccessOverride: String? = null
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
                    val msg = spokenSuccessOverride ?: if (dupCount > 0) {
                        "Your report has been submitted. $dupCount similar report nearby flagged for review."
                    } else {
                        "Your report has been submitted."
                    }
                    _reportState.update { it.copy(isSubmitting = false, successMessage = msg) }
                    _voicePromptBanner.value = msg
                    speakUrgent(msg)
                    refreshNearbyHazards(announceSummary = false)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Network unavailable. Could not submit report."
                    _reportState.update { it.copy(isSubmitting = false, errorMessage = msg) }
                    _voicePromptBanner.value = msg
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
            text = "PathSense voice and haptic check. Warning! Pothole detected ahead.",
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

    fun speakInstruction(text: String) {
        ttsEngine.speakInstruction(
            text = text,
            voiceEnabled = preferences.config.value.voiceGuidanceEnabled,
            flush = true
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
        ttsEngine.updateVoiceParameters(
            rate = cfg.speechRate,
            pitch = cfg.speechPitch,
            volume = cfg.speechVolume,
            langTag = cfg.speechLanguageTag
        )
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
        container.compassProvider.stop()
        voiceRecognitionManager.cancelAndDestroy()
        ttsEngine.shutdown()
        detector.close()
    }
}
