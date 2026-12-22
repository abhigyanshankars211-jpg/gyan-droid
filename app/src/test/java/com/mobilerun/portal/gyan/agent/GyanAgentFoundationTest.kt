package com.mobilerun.portal.gyan.agent

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class GyanAgentFoundationTest {

    @Test
    fun localInterpreterOnlyParsesExplicitSupportedRequests() {
        val interpreter = LocalCommandInterpreter()
        assertEquals("state", interpreter.parse("device status")?.command?.method)
        assertEquals("packages", interpreter.parse("ऐप दिखाओ")?.command?.method)
        assertTrue(interpreter.parse("send a message to my friend") == null)
    }

    @Test
    fun sensitiveActionsRequireConfirmation() {
        val policy = DeviceActionPolicy()
        assertTrue(policy.evaluate(DeviceCommand("sms/send")) is PolicyDecision.NeedsConfirmation)
        assertTrue(policy.evaluate(DeviceCommand("keyboard/input")) is PolicyDecision.NeedsConfirmation)
    }

    @Test
    fun unknownActionsAreBlocked() {
        val decision = DeviceActionPolicy().evaluate(DeviceCommand("shell/exec"))
        assertTrue(decision is PolicyDecision.Blocked)
    }

    @Test
    fun readOnlyActionsAreAllowed() {
        val decision = DeviceActionPolicy().evaluate(DeviceCommand("state"))
        assertTrue(decision is PolicyDecision.Allowed)
    }
}
