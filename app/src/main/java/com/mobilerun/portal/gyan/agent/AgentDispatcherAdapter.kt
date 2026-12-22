package com.mobilerun.portal.gyan.agent

import com.mobilerun.portal.api.ApiResponse
import com.mobilerun.portal.service.ActionDispatcher
import org.json.JSONObject
import java.util.concurrent.CompletableFuture

/**
 * Connects the AI planning/policy layer to the existing ActionDispatcher.
 *
 * No command is run while it is being planned. Sensitive commands are returned to the UI
 * and can only be dispatched by calling confirmAndExecute after the user approves them.
 */
class AgentDispatcherAdapter(
    private val coordinator: AgentToolCoordinator,
    private val dispatcher: ActionDispatcher,
) {
    sealed class Outcome {
        data class Reply(val text: String) : Outcome()
        data class Executed(val response: ApiResponse) : Outcome()
        data class AwaitingConfirmation(
            val command: DeviceCommand,
            val reason: String,
            val reply: String,
        ) : Outcome()
        data class Rejected(val reason: String) : Outcome()
    }

    fun handle(request: AgentRequest): CompletableFuture<Outcome> {
        val result = CompletableFuture<Outcome>()
        coordinator.handle(request).whenComplete { decision, error ->
            if (error != null || decision == null) {
                result.complete(Outcome.Reply("I couldn't process that request. Please try again."))
                return@whenComplete
            }
            when (decision) {
                is AgentToolCoordinator.Result.Reply ->
                    result.complete(Outcome.Reply(decision.text))
                is AgentToolCoordinator.Result.Rejected ->
                    result.complete(Outcome.Rejected(decision.text))
                is AgentToolCoordinator.Result.Ready ->
                    result.complete(Outcome.Executed(dispatch(decision.command)))
                is AgentToolCoordinator.Result.ConfirmationRequired ->
                    result.complete(
                        Outcome.AwaitingConfirmation(
                            command = decision.command,
                            reason = decision.reason,
                            reply = decision.plan.reply,
                        )
                    )
            }
        }
        return result
    }

    /**
     * Call only from the positive/approve button in the app's confirmation UI.
     * Re-check the policy so callers cannot use this method to bypass the allow-list.
     */
    fun confirmAndExecute(command: DeviceCommand): ApiResponse =
        when (coordinator.evaluateForConfirmation(command)) {
            true -> dispatch(command)
            false -> ApiResponse.Error("This command is not awaiting an approved confirmation.")
        }

    private fun dispatch(command: DeviceCommand): ApiResponse {
        val method = command.method.trim().removePrefix("/").lowercase()
        return dispatcher.dispatch(
            action = method,
            params = JSONObject(command.params.toString()),
            origin = ActionDispatcher.Origin.WEBSOCKET_LOCAL,
        )
    }
}
