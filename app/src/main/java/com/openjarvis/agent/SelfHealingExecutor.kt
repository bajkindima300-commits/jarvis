package com.openjarvis.agent

import android.content.Context
import com.openjarvis.accessibility.ScreenReader
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.llm.UniversalAdapter
import kotlinx.coroutines.delay

class SelfHealingExecutor(private val context: Context) {

    private val screenReader = ScreenReader(context)
    private val llm = UniversalAdapter(context)

    private val maxAttempts = 3
    private val baseDelayMs = 1000L

    suspend fun executeWithHealing(
        action: Action,
        context: ExecutionContext,
        attempt: Int = 1
    ): ActionResult {
        val result = tryExecuteAction(action)
        if (result is ActionResult.Success) return result

        if (attempt >= maxAttempts) {
            val reason = (result as? ActionResult.Failed)?.reason ?: "Action failed"
            return ActionResult.Failed("$reason (attempted $maxAttempts times)")
        }

        val currentScreen = screenReader.extractAllText()
        val healingPrompt = buildHealingPrompt(action, context, currentScreen, attempt)
        val alternativeResponse = try {
            llm.complete(healingPrompt.first, healingPrompt.second).getOrNull()
        } catch (_: Exception) {
            null
        }

        delay(baseDelayMs * attempt)

        val alternativeAction = alternativeResponse?.let(::parseActionFromLLM)
        if (alternativeAction != null && alternativeAction.action != action.action) {
            return executeWithHealing(alternativeAction, context, attempt + 1)
        }

        return executeWithHealing(action, context, attempt + 1)
    }

    private fun tryExecuteAction(action: Action): ActionResult {
        val service = JarvisAccessibilityService.instance
            ?: return ActionResult.Failed("Accessibility service is not connected")

        return try {
            val succeeded = when (action.action) {
                Action.TAP -> {
                    val text = action.text?.takeIf { it.isNotBlank() }
                        ?: return ActionResult.Failed("Tap action has no target text")
                    service.tapByText(text)
                }
                Action.TYPE -> {
                    val value = action.value
                        ?: return ActionResult.Failed("Type action has no text")
                    service.typeText(value)
                }
                Action.OPEN_APP -> {
                    val packageName = action.packageName
                    if (!packageName.isNullOrBlank()) {
                        service.openAppByPackage(packageName)
                    } else {
                        val label = action.label?.takeIf { it.isNotBlank() }
                            ?: return ActionResult.Failed("Open-app action has no package or label")
                        service.openAppByLabel(label)
                    }
                }
                Action.PRESS_BACK -> service.pressBack()
                Action.PRESS_HOME -> service.pressHome()
                Action.PRESS_RECENTS -> service.pressRecents()
                else -> return ActionResult.Failed("Unsupported action for self-healing executor: ${action.action}")
            }

            if (succeeded) {
                ActionResult.Success("Action ${action.action} completed")
            } else {
                ActionResult.Failed("Accessibility action ${action.action} returned false")
            }
        } catch (e: Exception) {
            ActionResult.Failed(e.message ?: "Unknown accessibility error")
        }
    }

    private fun buildHealingPrompt(
        action: Action,
        context: ExecutionContext,
        currentScreen: String,
        attempt: Int
    ): Pair<String, String> {
        val system = """
Action failed: ${action.action}
Expected state: ${context.expectedState ?: "task completion"}
Current screen: ${currentScreen.take(500)}
Attempt: $attempt/$maxAttempts

Suggest one alternative action from this supported set only:
open_app, tap, type, press_back, press_home, press_recents.
Return one Action JSON object only. Never claim an action succeeded.
        """.trimIndent()

        val user = """
The action failed. Current screen text: "${currentScreen.take(1000)}"
Suggest one safe alternative action, or return an empty object if none is suitable.
        """.trimIndent()

        return system to user
    }

    private fun parseActionFromLLM(llmResponse: String): Action? {
        return try {
            val clean = llmResponse.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val json = org.json.JSONObject(clean)
            Action(
                action = json.getString("action"),
                text = json.optString("text").takeIf { it.isNotBlank() },
                value = json.optString("value").takeIf { it.isNotBlank() },
                packageName = json.optString("package").takeIf { it.isNotBlank() },
                label = json.optString("label").takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            null
        }
    }

    data class ExecutionContext(
        val expectedState: String?,
        val phaseId: String,
        val previousPhaseOutcome: String?,
        val screenBefore: String
    )

    sealed class ActionResult {
        data class Success(val message: String) : ActionResult()
        data class Failed(val reason: String) : ActionResult()
    }
}
