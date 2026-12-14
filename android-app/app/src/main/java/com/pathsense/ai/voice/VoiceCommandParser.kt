package com.pathsense.ai.voice

sealed class VoiceIntent {
    data object NavigateHome : VoiceIntent()
    data object GoBack : VoiceIntent()
    data class SearchNearbyHazards(val categoryFilter: String? = null) : VoiceIntent()
    data object NextHazard : VoiceIntent()
    data object RepeatLastAlert : VoiceIntent()
    data object RepeatInstructions : VoiceIntent()
    data class StartHazardReport(val categorySlug: String? = null) : VoiceIntent()
    data class StartRouteNavigation(val destinationQuery: String? = null) : VoiceIntent()
    data object StopRouteNavigation : VoiceIntent()
    data object AnnounceLocationAndRoute : VoiceIntent()
    data object OpenLiveDetection : VoiceIntent()
    data object OpenProfile : VoiceIntent()
    data object OpenSettings : VoiceIntent()
    data object OpenLogin : VoiceIntent()
    data object ContinueOffline : VoiceIntent()
    data object Help : VoiceIntent()
    data object RequestEmergencyAssistance : VoiceIntent()
    data object ConfirmEmergencyAssistance : VoiceIntent()
    data class AdjustSpeechRate(val delta: Float) : VoiceIntent()
    data class AdjustSpeechVolume(val delta: Float) : VoiceIntent()
    data class SetVoiceGuidance(val enabled: Boolean) : VoiceIntent()
    data object Affirmative : VoiceIntent()
    data object Negative : VoiceIntent()
    data class FreeText(val rawText: String) : VoiceIntent()
}

object VoiceCommandParser {

    private val CATEGORY_KEYWORDS = linkedMapOf(
        "pothole" to "pothole",
        "potholes" to "pothole",
        "stair" to "stairs",
        "stairs" to "stairs",
        "step down" to "stairs",
        "steps" to "stairs",
        "construction" to "construction",
        "barrier" to "construction",
        "roadwork" to "construction",
        "blocked path" to "blocked_path",
        "path blocked" to "blocked_path",
        "motorcycle" to "blocked_path",
        "bike" to "blocked_path",
        "uneven" to "uneven_surface",
        "broken pavement" to "uneven_surface",
        "crack" to "uneven_surface",
        "traffic" to "traffic",
        "manhole" to "obstacle",
        "obstacle" to "obstacle",
        "obstacles" to "obstacle"
    )

    fun normalize(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun extractCategory(normalized: String): String? {
        for ((phrase, slug) in CATEGORY_KEYWORDS) {
            if (normalized.contains(phrase)) {
                return slug
            }
        }
        return null
    }

    fun parse(rawTranscript: String): VoiceIntent {
        val text = normalize(rawTranscript)
        if (text.isEmpty()) return VoiceIntent.FreeText("")

        // Explicit emergency confirmation phrase first so it doesn't collide with generic "yes" or "emergency"
        if (text == "confirm emergency" || text == "yes emergency" || text == "confirm sos") {
            return VoiceIntent.ConfirmEmergencyAssistance
        }

        // Affirmative / Negative (checked cleanly for short dialogue responses)
        if (text in setOf("yes", "yeah", "yep", "confirm", "submit", "submit it", "yes submit", "sure", "ok", "okay", "do it")) {
            return VoiceIntent.Affirmative
        }
        if (text in setOf("no", "nope", "cancel", "abort", "never mind", "nevermind", "dont submit", "do not submit")) {
            return VoiceIntent.Negative
        }

        // Emergency assistance request (gated behind confirmation in dialogue manager)
        if (text.contains("emergency") || text == "sos" || text.contains("call emergency")) {
            return VoiceIntent.RequestEmergencyAssistance
        }

        // Repeat instructions vs repeat alert/hazard
        if (text.contains("repeat instruction") || text == "instructions" || text.contains("what should i do")) {
            return VoiceIntent.RepeatInstructions
        }
        if (text == "repeat" || text.contains("repeat alert") || text.contains("repeat hazard") ||
            text.contains("repeat that") || text.contains("say again") || text.contains("say that again")
        ) {
            return VoiceIntent.RepeatLastAlert
        }

        // Help
        if (text == "help" || text == "help me" || text.contains("what can i say") || text.contains("voice commands")) {
            return VoiceIntent.Help
        }

        // Go back
        if (text == "back" || text == "go back" || text.contains("previous screen") || text == "return") {
            return VoiceIntent.GoBack
        }

        // Home
        if (text == "home" || text.contains("open home") || text.contains("go home") || text.contains("main screen")) {
            return VoiceIntent.NavigateHome
        }

        // Profile
        if (text.contains("my profile") || text.contains("open profile") || text == "profile" || text == "my account") {
            return VoiceIntent.OpenProfile
        }

        // Settings
        if (text.contains("open settings") || text == "settings" || text.contains("accessibility settings")) {
            return VoiceIntent.OpenSettings
        }

        // Auth shortcuts
        if (text.contains("continue offline") || text == "offline mode" || text == "use offline") {
            return VoiceIntent.ContinueOffline
        }
        if (text == "sign in" || text == "login" || text == "log in" || text.contains("open login")) {
            return VoiceIntent.OpenLogin
        }

        // Speech adjustments
        if (text.contains("speak faster") || text.contains("faster") || text.contains("increase speed")) {
            return VoiceIntent.AdjustSpeechRate(+0.15f)
        }
        if (text.contains("speak slower") || text.contains("slower") || text.contains("decrease speed")) {
            return VoiceIntent.AdjustSpeechRate(-0.15f)
        }
        if (text.contains("louder") || text.contains("increase volume") || text.contains("volume up")) {
            return VoiceIntent.AdjustSpeechVolume(+0.15f)
        }
        if (text.contains("quieter") || text.contains("softer") || text.contains("decrease volume") || text.contains("volume down")) {
            return VoiceIntent.AdjustSpeechVolume(-0.15f)
        }
        if (text.contains("mute voice") || text.contains("turn off voice")) {
            return VoiceIntent.SetVoiceGuidance(false)
        }
        if (text.contains("enable voice") || text.contains("turn on voice") || text.contains("unmute voice")) {
            return VoiceIntent.SetVoiceGuidance(true)
        }

        // Next hazard result
        if (text.contains("next hazard") || text.contains("next result") || text.contains("tell me about the next")) {
            return VoiceIntent.NextHazard
        }

        // Nearby hazard search (including category queries like "Are there any potholes nearby?")
        if (text.contains("nearby") || text.contains("near me") || text.contains("around me") ||
            text.contains("find hazard") || text.contains("search hazard") || text.contains("check hazard") ||
            text.startsWith("are there any")
        ) {
            val category = extractCategory(text)
            return VoiceIntent.SearchNearbyHazards(categoryFilter = category)
        }

        // Conversational hazard reporting ("Report a hazard", "Report a pothole", etc.)
        if (text.startsWith("report") || text.contains("report a ") || text.contains("report hazard")) {
            val category = extractCategory(text)
            return VoiceIntent.StartHazardReport(categorySlug = category)
        }

        // Stop / update route navigation
        if (text.contains("stop navigation") || text.contains("end navigation") || text.contains("cancel navigation") || text.contains("stop route")) {
            return VoiceIntent.StopRouteNavigation
        }
        if (text.contains("where am i") || text.contains("route update") || text.contains("next instruction") || text.contains("my location")) {
            return VoiceIntent.AnnounceLocationAndRoute
        }

        // Live camera AI detection vs Route navigation
        if (text.contains("start detection") || text.contains("open camera") || text.contains("scan hazard") || text.contains("camera detection")) {
            return VoiceIntent.OpenLiveDetection
        }
        if (text.contains("start navigation") || text.contains("open navigation") || text.startsWith("navigate") || text.contains("guide me") || text.contains("start route")) {
            val destination = extractDestinationQuery(rawTranscript)
            return VoiceIntent.StartRouteNavigation(destinationQuery = destination)
        }

        return VoiceIntent.FreeText(rawTranscript.trim())
    }

    fun isOfflineCapable(intent: VoiceIntent): Boolean {
        return when (intent) {
            is VoiceIntent.SearchNearbyHazards,
            is VoiceIntent.StartHazardReport -> false
            else -> true
        }
    }

    private fun extractDestinationQuery(raw: String): String? {
        val match = Regex("""(?i)\b(?:navigate|guide me|start navigation|route)\s+(?:to\s+)?(.+)""").find(raw.trim())
            ?: return null
        val dest = match.groupValues[1].trim()
        return dest.takeIf { it.isNotEmpty() && !it.equals("navigation", ignoreCase = true) }
    }
}
