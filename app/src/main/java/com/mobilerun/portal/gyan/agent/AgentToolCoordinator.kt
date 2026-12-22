package com.mobilerun.portal.gyan.agent

import org.json.JSONObject
import java.util.concurrent.CompletableFuture

/**
 * Single entry point for AI tool use.
 *
 * Converts provider output into a policy decision. It deliberately does not execute commands;
 * callers must route Allowed commands through the existing device dispatcher and must obtain
 * an explicit user confirmation for NeedsConfirmation commands.
 */
class AgentToolCoordinator(
    private val engine: HybridAgentEngine,
    private val policy: DeviceActionPolicy = DeviceActionPolicy(),
) {
    sealed class Result {
        data class Reply(val text: String) : Result()
        data class Ready(val plan: AgentPlan, val command: DeviceCommand) : Result()
        data class ConfirmationRequired(
            val plan: AgentPlan,
            val command: DeviceCommand,
            val reason: String,
        ) : Result()
        data class Rejected(val text: String) : Result()
    }

    /** Revalidates a command when the user approves a sensitive-action prompt. */
    fun evaluateForConfirmation(command: DeviceCommand): Boolean {
        if (validate(command) != null) return false
        return policy.evaluate(command) is PolicyDecision.NeedsConfirmation
    }

    fun handle(request: AgentRequest): CompletableFuture<Result> {
        val result = CompletableFuture<Result>()
        engine.plan(request).whenComplete { plan, error ->
            if (error != null || plan == null) {
                result.complete(Result.Reply("I couldn't prepare that request. Please try again."))
                return@whenComplete
            }

            val command = plan.command
            if (command == null) {
                result.complete(Result.Reply(plan.reply))
                return@whenComplete
            }

            val validationError = validate(command)
            if (validationError != null) {
                result.complete(Result.Rejected(validationError))
                return@whenComplete
            }

            when (val decision = policy.evaluate(command)) {
                is PolicyDecision.Allowed ->
                    result.complete(Result.Ready(plan, decision.command))
                is PolicyDecision.NeedsConfirmation ->
                    result.complete(Result.ConfirmationRequired(plan, decision.command, decision.reason))
                is PolicyDecision.Blocked ->
                    result.complete(Result.Rejected(decision.reason))
            }
        }
        return result
    }

    /**
     * Basic structural validation before a command reaches the dispatcher.
     * The dispatcher remains responsible for authoritative method-specific validation.
     */
    private fun validate(command: DeviceCommand): String? {
        val method = command.method.trim().removePrefix("/").lowercase()
        if (method.isBlank()) return "The AI returned an empty tool name."
        if (method.length > 100 || method.any { it.isWhitespace() }) {
            return "The AI returned an invalid tool name."
        }

        val params = command.params
        if (params.length() > 40) return "The tool request contains too many parameters."
        val iterator = params.keys()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (key.isBlank() || key.length > 100) return "The tool request contains an invalid parameter name."
            val value = params.opt(key)
            if (value is String && value.length > 8_000) {
                return "The tool request contains an oversized parameter."
            }
            if (value == JSONObject.NULL) return "The tool request contains a missing parameter value."
        }

        when (method) {
            "sms/send" -> if (params.optString("to").isBlank() || params.optString("message").isBlank()) {
                return "A recipient and message are required before sending an SMS."
            }
            "app/deep-link" -> if (params.optString("deepLink").isBlank()) {
                return "A destination deepLink is required."
            }
            "files/delete" -> if (params.optString("path").isBlank()) {
                return "A file path is required before deleting a file."
            }
            "files/upload" -> if (params.optString("path").isBlank() || params.optString("data").isBlank()) {
                return "A destination path and base64 file data are required for upload."
            }
            "files/push" -> if (params.optString("url").isBlank() || params.optString("path").isBlank()) {
                return "A source URL and destination path are required for file push."
            }
            "install" -> {
                val urls = params.optJSONArray("urls")
                if (urls == null || urls.length() == 0) {
                    return "At least one APK download URL is required for installation."
                }
            }
        }
        return null
    }
}
