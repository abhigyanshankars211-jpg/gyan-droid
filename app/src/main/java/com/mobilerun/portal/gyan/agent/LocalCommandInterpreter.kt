package com.mobilerun.portal.gyan.agent

/**
 * A deliberately conservative offline parser for a tiny set of explicit commands.
 * It is not an LLM and never guesses package names or executes arbitrary text.
 * Unrecognized requests should be passed to HybridAgentEngine for planning.
 */
class LocalCommandInterpreter {
    fun parse(text: String): AgentPlan? {
        val input = text.trim()
        if (input.isEmpty()) return null
        val normalized = input.lowercase()

        return when {
            normalized in setOf("phone status", "device status", "फोन स्टेटस", "डिवाइस स्टेटस") ->
                AgentPlan("Device status requested.", DeviceCommand("state", userSummary = "Read device state"))

            normalized in setOf("list apps", "show apps", "मेरे ऐप दिखाओ", "ऐप दिखाओ") ->
                AgentPlan("Installed launchable apps requested.", DeviceCommand("packages", userSummary = "List apps"))

            normalized in setOf("take screenshot", "screenshot", "स्क्रीनशॉट लो") ->
                AgentPlan("Screenshot requested.", DeviceCommand("screenshot", userSummary = "Capture screen"))

            normalized in setOf("what time is it", "time", "समय बताओ", "टाइम बताओ") ->
                AgentPlan("Current device time requested.", DeviceCommand("time", userSummary = "Read device time"))

            else -> null
        }
    }
}
