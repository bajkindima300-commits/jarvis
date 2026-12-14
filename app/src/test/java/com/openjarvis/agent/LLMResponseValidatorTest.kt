package com.openjarvis.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LLMResponseValidatorTest {

    @Test
    fun acceptsOnlySupportedExecutableActions() {
        val result = LLMResponseValidator.validate(
            """[{"action":"open_app","package":"com.android.settings"},{"action":"tap","text":"Network"}]"""
        )
        assertTrue(result.isValid)
        assertEquals(2, result.actions.size)
    }

    @Test
    fun rejectsUnknownActionsWithoutExecutingPartialPlan() {
        val result = LLMResponseValidator.validate(
            """[{"action":"open_app","package":"com.android.settings"},{"action":"delete_everything"}]"""
        )
        assertFalse(result.isValid)
        assertTrue(result.actions.isEmpty())
    }

    @Test
    fun rejectsActionsMissingRequiredFields() {
        val result = LLMResponseValidator.validate("""[{"action":"type"}]""")
        assertFalse(result.isValid)
        assertTrue(result.actions.isEmpty())
    }

    @Test
    fun rejectsEmptyPlans() {
        assertFalse(LLMResponseValidator.validate("[]").isValid)
    }

    @Test
    fun rejectsPlansAboveSafetyLimit() {
        val actions = (1..13).joinToString(",") { """{"action":"press_back"}""" }
        val result = LLMResponseValidator.validate("[$actions]")
        assertFalse(result.isValid)
        assertTrue(result.actions.isEmpty())
    }

    @Test
    fun rejectsMalformedJson() {
        assertFalse(LLMResponseValidator.validate("""[{"action":""").isValid)
    }
}
