package com.mobilerun.portal.gyan.agent

import com.mobilerun.portal.api.ApiResponse
import com.mobilerun.portal.service.ActionDispatcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture

class AgentDispatcherAdapterTest {

    private fun engineFor(plan: AgentPlan): HybridAgentEngine =
        HybridAgentEngine(
            listOf(
                object : AgentProvider {
                    override val providerName = "test"
                    override fun plan(request: AgentRequest) = CompletableFuture.completedFuture(plan)
                }
            )
        )

    @Test
    fun readOnlyCommandIsDispatchedThroughExistingDispatcher() {
        val dispatcher = mockk<ActionDispatcher>()
        every {
            dispatcher.dispatch("state", any(), ActionDispatcher.Origin.WEBSOCKET_LOCAL)
        } returns ApiResponse.Success("device state")

        val adapter = AgentDispatcherAdapter(
            AgentToolCoordinator(engineFor(AgentPlan("Checking device", DeviceCommand("state")))),
            dispatcher,
        )

        val outcome = adapter.handle(AgentRequest("device status")).get()
        assertTrue(outcome is AgentDispatcherAdapter.Outcome.Executed)
        verify(exactly = 1) {
            dispatcher.dispatch("state", any(), ActionDispatcher.Origin.WEBSOCKET_LOCAL)
        }
    }

    @Test
    fun sensitiveCommandWaitsForConfirmationAndDoesNotDispatchEarly() {
        val dispatcher = mockk<ActionDispatcher>()
        val command = DeviceCommand(
            method = "sms/send",
            params = JSONObject().put("to", "+911234567890").put("message", "Hello"),
            userSummary = "Send SMS",
        )
        every {
            dispatcher.dispatch("sms/send", any(), ActionDispatcher.Origin.WEBSOCKET_LOCAL)
        } returns ApiResponse.Success("sent")

        val adapter = AgentDispatcherAdapter(
            AgentToolCoordinator(engineFor(AgentPlan("I can send the SMS.", command))),
            dispatcher,
        )

        val outcome = adapter.handle(AgentRequest("send SMS")).get()
        assertTrue(outcome is AgentDispatcherAdapter.Outcome.AwaitingConfirmation)
        verify(exactly = 0) { dispatcher.dispatch(any(), any(), any()) }

        val response = adapter.confirmAndExecute(command)
        assertEquals(ApiResponse.Success("sent"), response)
        verify(exactly = 1) {
            dispatcher.dispatch("sms/send", any(), ActionDispatcher.Origin.WEBSOCKET_LOCAL)
        }
    }

    @Test
    fun confirmationMethodCannotDispatchReadOnlyCommand() {
        val dispatcher = mockk<ActionDispatcher>(relaxed = true)
        val adapter = AgentDispatcherAdapter(
            AgentToolCoordinator(engineFor(AgentPlan("No action", null))),
            dispatcher,
        )

        val response = adapter.confirmAndExecute(DeviceCommand("state"))
        assertTrue(response is ApiResponse.Error)
        verify(exactly = 0) { dispatcher.dispatch(any(), any(), any()) }
    }
}
