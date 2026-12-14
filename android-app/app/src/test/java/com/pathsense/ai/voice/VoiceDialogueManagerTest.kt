package com.pathsense.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceDialogueManagerTest {

    @Test
    fun conversationalHazardReport_executesFullMultiTurnFlow() {
        val manager = VoiceDialogueManager()

        val step1 = manager.handleUtterance("Report a pothole.")
        assertTrue(step1 is DialogueOutcome.PromptUser)
        assertEquals("Reporting pothole. Describe the hazard.", (step1 as DialogueOutcome.PromptUser).spokenPrompt)
        assertTrue(step1.listenAfterSpeech)
        assertTrue(manager.state is DialogueState.AwaitingReportDescription)

        val step2 = manager.handleUtterance("There is a large pothole near the road.")
        assertTrue(step2 is DialogueOutcome.PromptUser)
        assertEquals("Should I submit this report?", (step2 as DialogueOutcome.PromptUser).spokenPrompt)
        assertTrue(step2.listenAfterSpeech)
        assertTrue(manager.state is DialogueState.AwaitingReportConfirmation)

        val step3 = manager.handleUtterance("Yes.")
        assertTrue(step3 is DialogueOutcome.SubmitReport)
        val submit = step3 as DialogueOutcome.SubmitReport
        assertEquals("pothole", submit.categorySlug)
        assertEquals("There is a large pothole near the road.", submit.description)
        assertEquals("HIGH", submit.severity)
        assertEquals(DialogueState.Idle, manager.state)
    }

    @Test
    fun conversationalHazardReport_allowsCancellationAndRejectsTooShortDescription() {
        val manager = VoiceDialogueManager()
        manager.handleUtterance("Report a hazard")
        assertEquals(DialogueState.AwaitingReportCategory, manager.state)

        val picked = manager.handleUtterance("stairs")
        assertTrue(picked is DialogueOutcome.PromptUser)
        assertEquals(DialogueState.AwaitingReportDescription("stairs"), manager.state)

        val tooShort = manager.handleUtterance("bad")
        assertTrue(tooShort is DialogueOutcome.PromptUser)
        assertTrue(manager.state is DialogueState.AwaitingReportDescription)

        val cancel = manager.handleUtterance("Cancel")
        assertTrue(cancel is DialogueOutcome.Cancelled)
        assertEquals(DialogueState.Idle, manager.state)
    }

    @Test
    fun emergencyAssistance_requiresExplicitConfirmationToPreventAccidentalTrigger() {
        val manager = VoiceDialogueManager()

        val initial = manager.handleUtterance("Emergency assistance")
        assertTrue(initial is DialogueOutcome.PromptUser)
        assertEquals(DialogueState.AwaitingEmergencyConfirmation, manager.state)

        val unrelated = manager.handleUtterance("hello")
        assertTrue(unrelated is DialogueOutcome.PromptUser)
        assertEquals(DialogueState.AwaitingEmergencyConfirmation, manager.state)

        val confirmed = manager.handleUtterance("Confirm emergency")
        assertTrue(confirmed is DialogueOutcome.ExecuteEmergencyGuidance)
        assertEquals(DialogueState.Idle, manager.state)
    }
}
