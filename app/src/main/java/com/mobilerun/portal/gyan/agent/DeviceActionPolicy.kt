package com.mobilerun.portal.gyan.agent

import org.json.JSONObject

enum class ActionRisk { READ_ONLY, REVERSIBLE, SENSITIVE }

data class DeviceCommand(
    val method: String,
    val params: JSONObject = JSONObject(),
    val risk: ActionRisk = ActionRisk.READ_ONLY,
    val userSummary: String = method,
)

sealed class PolicyDecision {
    data class Allowed(val command: DeviceCommand) : PolicyDecision()
    data class NeedsConfirmation(val command: DeviceCommand, val reason: String) : PolicyDecision()
    data class Blocked(val reason: String) : PolicyDecision()
}

/**
 * Allow-list for AI-originated device commands. Unknown methods are denied by default.
 * The UI must show a human-readable confirmation before executing sensitive commands.
 */
class DeviceActionPolicy {
    private val readOnlyMethods = setOf(
        "ping", "state", "packages", "version", "time", "timezone/get",
        "screenshot", "clipboard/get", "sms/capabilities"
    )
    private val reversibleMethods = setOf(
        "tap", "swipe", "global", "app", "app/stop",
        "keyboard/clear", "keyboard/key"
    )
    private val sensitiveMethods = setOf(
        "sms/send", "install", "files/delete", "files/upload", "files/push",
        "keyboard/input", "clipboard/set",
        "app/deep-link", "cloud/reconnectAfterRestart/set"
    )

    fun evaluate(command: DeviceCommand): PolicyDecision {
        val method = command.method.trim().removePrefix("/").lowercase()
        val normalized = command.copy(method = method)
        return when {
            method in readOnlyMethods -> PolicyDecision.Allowed(normalized.copy(risk = ActionRisk.READ_ONLY))
            method in reversibleMethods -> PolicyDecision.Allowed(normalized.copy(risk = ActionRisk.REVERSIBLE))
            method in sensitiveMethods -> PolicyDecision.NeedsConfirmation(
                normalized.copy(risk = ActionRisk.SENSITIVE),
                "This action may send a message, install software, delete or upload data, or change cloud access."
            )
            method.startsWith("triggers/") -> PolicyDecision.NeedsConfirmation(
                normalized.copy(risk = ActionRisk.SENSITIVE),
                "Automation rules can perform actions later. Review the rule before enabling it."
            )
            else -> PolicyDecision.Blocked("This device action is not enabled for AI execution.")
        }
    }
}
