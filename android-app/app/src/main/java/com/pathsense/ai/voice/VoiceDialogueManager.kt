package com.pathsense.ai.voice

sealed class DialogueState {
    data object Idle : DialogueState()
    data object AwaitingReportCategory : DialogueState()
    data class AwaitingReportDescription(val categorySlug: String) : DialogueState()
    data class AwaitingReportConfirmation(
        val categorySlug: String,
        val description: String,
        val severity: String
    ) : DialogueState()

    data object AwaitingEmergencyConfirmation : DialogueState()
    data object AwaitingDestinationQuery : DialogueState()
}

sealed class DialogueOutcome {
    data class PromptUser(val spokenPrompt: String, val listenAfterSpeech: Boolean) : DialogueOutcome()
    data class SubmitReport(
        val categorySlug: String,
        val description: String,
        val severity: String
    ) : DialogueOutcome()

    data class StartNavigation(val destinationQuery: String?) : DialogueOutcome()
    data object ExecuteEmergencyGuidance : DialogueOutcome()
    data class Cancelled(val spokenMessage: String) : DialogueOutcome()
    data class DelegateIntent(val intent: VoiceIntent) : DialogueOutcome()
}

/**
 * Pure Kotlin multi-turn conversational dialogue engine for voice-first workflows:
 * 1) Conversational hazard reporting (category -> description -> confirmation -> backend submit)
 * 2) Emergency assistance confirmation gate (prevents accidental triggers)
 * 3) Optional destination input for route navigation
 */
class VoiceDialogueManager {

    var state: DialogueState = DialogueState.Idle
        private set

    fun startReportFlow(prefilledCategory: String?): DialogueOutcome {
        return if (prefilledCategory != null) {
            state = DialogueState.AwaitingReportDescription(prefilledCategory)
            DialogueOutcome.PromptUser(
                spokenPrompt = "Reporting $prefilledCategory. Describe the hazard.",
                listenAfterSpeech = true
            )
        } else {
            state = DialogueState.AwaitingReportCategory
            DialogueOutcome.PromptUser(
                spokenPrompt = "Which hazard category? Say pothole, obstacle, stairs, construction, or blocked path.",
                listenAfterSpeech = true
            )
        }
    }

    fun startEmergencyFlow(): DialogueOutcome {
        state = DialogueState.AwaitingEmergencyConfirmation
        return DialogueOutcome.PromptUser(
            spokenPrompt = "Emergency assistance requested. Say confirm emergency to hear your GPS location and emergency guidance, or say cancel.",
            listenAfterSpeech = true
        )
    }

    fun handleUtterance(rawTranscript: String): DialogueOutcome {
        val intent = VoiceCommandParser.parse(rawTranscript)
        val current = state

        // Global escape hatches inside any multi-turn flow
        if (current != DialogueState.Idle &&
            (intent is VoiceIntent.Negative || intent is VoiceIntent.GoBack)
        ) {
            state = DialogueState.Idle
            return DialogueOutcome.Cancelled("Cancelled.")
        }

        return when (current) {
            DialogueState.Idle -> handleIdle(intent)
            DialogueState.AwaitingReportCategory -> handleReportCategory(rawTranscript, intent)
            is DialogueState.AwaitingReportDescription -> handleReportDescription(current.categorySlug, rawTranscript)
            is DialogueState.AwaitingReportConfirmation -> handleReportConfirmation(current, intent)
            DialogueState.AwaitingEmergencyConfirmation -> handleEmergencyConfirmation(intent)
            DialogueState.AwaitingDestinationQuery -> handleDestinationQuery(rawTranscript, intent)
        }
    }

    fun reset() {
        state = DialogueState.Idle
    }

    private fun handleIdle(intent: VoiceIntent): DialogueOutcome {
        return when (intent) {
            is VoiceIntent.StartHazardReport -> startReportFlow(intent.categorySlug)
            VoiceIntent.RequestEmergencyAssistance -> startEmergencyFlow()
            else -> DialogueOutcome.DelegateIntent(intent)
        }
    }

    private fun handleReportCategory(rawTranscript: String, intent: VoiceIntent): DialogueOutcome {
        if (intent is VoiceIntent.Help) {
            return DialogueOutcome.PromptUser(
                spokenPrompt = "Say pothole, obstacle, stairs, construction, or blocked path, or say cancel.",
                listenAfterSpeech = true
            )
        }
        val category = VoiceCommandParser.extractCategory(VoiceCommandParser.normalize(rawTranscript))
        if (category == null) {
            return DialogueOutcome.PromptUser(
                spokenPrompt = "I did not recognize that category. Say pothole, obstacle, stairs, construction, or blocked path.",
                listenAfterSpeech = true
            )
        }
        state = DialogueState.AwaitingReportDescription(category)
        return DialogueOutcome.PromptUser(
            spokenPrompt = "Describe the hazard.",
            listenAfterSpeech = true
        )
    }

    private fun handleReportDescription(categorySlug: String, rawTranscript: String): DialogueOutcome {
        val trimmed = rawTranscript.trim()
        if (trimmed.length < 5) {
            return DialogueOutcome.PromptUser(
                spokenPrompt = "Please provide a slightly longer description of the hazard.",
                listenAfterSpeech = true
            )
        }
        val inferredSeverity = inferSeverity(categorySlug, trimmed)
        state = DialogueState.AwaitingReportConfirmation(
            categorySlug = categorySlug,
            description = trimmed,
            severity = inferredSeverity
        )
        return DialogueOutcome.PromptUser(
            spokenPrompt = "Should I submit this report?",
            listenAfterSpeech = true
        )
    }

    private fun handleReportConfirmation(
        pending: DialogueState.AwaitingReportConfirmation,
        intent: VoiceIntent
    ): DialogueOutcome {
        return when (intent) {
            VoiceIntent.Affirmative -> {
                state = DialogueState.Idle
                DialogueOutcome.SubmitReport(
                    categorySlug = pending.categorySlug,
                    description = pending.description,
                    severity = pending.severity
                )
            }
            VoiceIntent.Negative -> {
                state = DialogueState.Idle
                DialogueOutcome.Cancelled("Report cancelled.")
            }
            else -> DialogueOutcome.PromptUser(
                spokenPrompt = "Please say yes to submit the report, or no to cancel.",
                listenAfterSpeech = true
            )
        }
    }

    private fun handleEmergencyConfirmation(intent: VoiceIntent): DialogueOutcome {
        return when (intent) {
            VoiceIntent.ConfirmEmergencyAssistance,
            VoiceIntent.Affirmative -> {
                state = DialogueState.Idle
                DialogueOutcome.ExecuteEmergencyGuidance
            }
            VoiceIntent.Negative -> {
                state = DialogueState.Idle
                DialogueOutcome.Cancelled("Emergency assistance cancelled.")
            }
            else -> DialogueOutcome.PromptUser(
                spokenPrompt = "Say confirm emergency to continue, or say cancel.",
                listenAfterSpeech = true
            )
        }
    }

    private fun handleDestinationQuery(rawTranscript: String, intent: VoiceIntent): DialogueOutcome {
        return if (intent is VoiceIntent.Negative) {
            state = DialogueState.Idle
            DialogueOutcome.Cancelled("Navigation cancelled.")
        } else {
            state = DialogueState.Idle
            DialogueOutcome.StartNavigation(rawTranscript.trim().takeIf { it.isNotEmpty() })
        }
    }

    companion object {
        fun inferSeverity(categorySlug: String, description: String): String {
            val lower = description.lowercase()
            if (lower.contains("open manhole") || lower.contains("dangerous") ||
                lower.contains("deep") || lower.contains("huge") || lower.contains("large")
            ) {
                return "HIGH"
            }
            return when (categorySlug) {
                "pothole", "stairs", "blocked_path" -> "HIGH"
                "traffic" -> "CRITICAL"
                else -> "MEDIUM"
            }
        }
    }
}
