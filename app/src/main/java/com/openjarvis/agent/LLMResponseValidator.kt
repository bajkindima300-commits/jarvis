package com.openjarvis.agent

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object LLMResponseValidator {

    private const val MAX_ACTIONS = 12

    private val knownActions = setOf(
        // Keep aligned with AgentCore.executeActions.
        "open_app", "tap", "type", "press_back", "press_home",
        "press_recents", "ai_prompt", "extract_text", "error"
    )
    
    fun validate(rawResponse: String): ValidationResult {
        val errors = mutableListOf<String>()
        
        val clean = rawResponse
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        
        if (!clean.startsWith("[") && !clean.startsWith("{")) {
            errors.add("Response is not JSON")
            return ValidationResult(false, emptyList(), errors, false)
        }
        
        val parsed = try {
            if (clean.startsWith("{")) {
                JSONArray("[$clean]")
            } else {
                JSONArray(clean)
            }
        } catch (e: JSONException) {
            errors.add("Invalid JSON: ${e.message}")
            return ValidationResult(false, emptyList(), errors, false)
        }
        
        val actions = mutableListOf<Action>()
        
        for (i in 0 until parsed.length()) {
            val obj = try {
                parsed.getJSONObject(i)
            } catch (e: Exception) {
                errors.add("Item $i is not an object")
                continue
            }
            
            val actionType = obj.optString("action", "")
            if (actionType.isBlank()) {
                errors.add("Item $i missing 'action' field")
                continue
            }
            
            if (actionType !in knownActions) {
                errors.add("Unknown action type: $actionType — skipping")
                continue
            }
            
            val action = parseAction(obj)
            val missingField = when (action.action) {
                Action.OPEN_APP -> if (action.packageName.isNullOrBlank() && action.label.isNullOrBlank()) "package or label" else null
                Action.TAP -> if (action.text.isNullOrBlank()) "text" else null
                Action.TYPE -> if (action.value.isNullOrBlank()) "value" else null
                Action.AI_PROMPT -> if (action.packageName.isNullOrBlank() || action.prompt.isNullOrBlank()) "package and prompt" else null
                Action.ERROR -> if (action.message.isNullOrBlank()) "message" else null
                else -> null
            }
            if (missingField != null) {
                errors.add("Item $i missing required field: $missingField")
                continue
            }
            actions.add(action)
        }

        if (parsed.length() > MAX_ACTIONS) {
            errors.add("Action plan exceeds the $MAX_ACTIONS-step safety limit")
            return ValidationResult(false, emptyList(), errors, false)
        }
        
        return ValidationResult(
            isValid = actions.isNotEmpty() && errors.isEmpty(),
            actions = if (errors.isEmpty()) actions else emptyList(),
            errors = errors,
            wasRepaired = false
        )
    }
    
    private fun parseAction(obj: JSONObject): Action {
        return Action(
            action = obj.getString("action"),
            packageName = obj.optString("package", null).takeIf { it.isNotBlank() },
            label = obj.optString("label", null).takeIf { it.isNotBlank() },
            text = obj.optString("text", null).takeIf { it.isNotBlank() },
            value = obj.optString("value", null).takeIf { it.isNotBlank() },
            hint = obj.optString("hint", null).takeIf { it.isNotBlank() },
            direction = obj.optString("direction", null).takeIf { it.isNotBlank() },
            x = if (obj.has("x")) obj.getInt("x") else null,
            y = if (obj.has("y")) obj.getInt("y") else null,
            distance = obj.optString("distance", null).takeIf { it.isNotBlank() },
            timeoutMs = obj.optLong("timeout_ms", 3000L),
            message = obj.optString("message", null).takeIf { it.isNotBlank() },
            prompt = obj.optString("prompt", null).takeIf { it.isNotBlank() },
            outputKey = obj.optString("outputKey", null).takeIf { it.isNotBlank() }
        )
    }
    
    data class ValidationResult(
        val isValid: Boolean,
        val actions: List<Action>,
        val errors: List<String>,
        val wasRepaired: Boolean
    )
}