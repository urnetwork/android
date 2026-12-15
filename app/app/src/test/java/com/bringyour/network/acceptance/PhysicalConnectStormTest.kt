package com.bringyour.network.acceptance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The storm launch, its verbs and the sampler's single run. */
class PhysicalConnectStormTest {
    @Test
    fun onlyAnExplicitDebugUnscopedHostedLaunchOptsIn() {
        assertFalse(physicalConnectStormRequested(null, HOSTED_H1_POLICY, true))
        assertFalse(physicalConnectStormRequested(null, HOSTED_H1_SCOPED_POLICY, true))
        assertFalse(physicalConnectStormRequested(null, "", false))
        assertTrue(physicalConnectStormRequested("1", HOSTED_H1_POLICY, true))
        assertThrows(IllegalStateException::class.java) { physicalConnectStormRequested("1", HOSTED_H1_POLICY, false) }
        for (policy in listOf(HOSTED_H1_SCOPED_POLICY, "", "hosted-h1-api-alt-off-v2")) {
            assertThrows(IllegalArgumentException::class.java) { physicalConnectStormRequested("1", policy, true) }
        }
        for (argument in listOf("", "0", "true", "2")) {
            assertThrows(IllegalArgumentException::class.java) { physicalConnectStormRequested(argument, HOSTED_H1_POLICY, true) }
        }
    }

    @Test
    fun stormVerbsRequireTheLaunchAndExactArguments() {
        requirePhysicalConnectStormCommand(true, "storm-sampler", "start")
        requirePhysicalConnectStormCommand(true, "storm-sampler", "stop")
        requirePhysicalConnectStormCommand(true, "storm-reconnect", "")
        for ((verb, argument) in listOf("storm-sampler" to "start", "storm-sampler" to "stop", "storm-reconnect" to "")) {
            assertThrows(IllegalArgumentException::class.java) { requirePhysicalConnectStormCommand(false, verb, argument) }
        }
        for ((verb, argument) in listOf("storm-sampler" to "", "storm-sampler" to "restart", "storm-reconnect" to "h1")) {
            assertThrows(IllegalArgumentException::class.java) { requirePhysicalConnectStormCommand(true, verb, argument) }
        }
        // Other verbs keep their own gates; this rule adds nothing to them.
        for (verb in listOf("phase", "connect", "disconnect", "free-memory", "probe", "snapshot", "finish")) {
            requirePhysicalConnectStormCommand(false, verb, "")
        }
    }

    @Test
    fun theSamplerRunsOnceBetweenOneStartAndOneStop() {
        val state = PhysicalStormSamplerState()
        assertFalse(state.running())
        assertThrows(IllegalStateException::class.java) { state.stop() }
        state.start()
        assertTrue(state.running())
        assertThrows(IllegalStateException::class.java) { state.start() }
        assertTrue(state.stop())
        assertFalse(state.running())
        assertThrows(IllegalStateException::class.java) { state.stop() }
        assertThrows(IllegalStateException::class.java) { state.start() }
        assertEquals(250L, STORM_SAMPLE_INTERVAL_MILLIS)
    }

    @Test
    fun theRunnerRefusesAStormLaunchBeforeTheAppStarts() {
        val hosted = mapOf(HOSTED_H1_POLICY_ARGUMENT to HOSTED_H1_POLICY, "class" to HOSTED_H1_SESSION_CLASS,
            "acceptanceBuildId" to "fixture-build")
        requireHostedH1Startup((hosted + (CONNECT_STORM_ARGUMENT to "1"))::get)
        val scoped = mapOf(HOSTED_H1_POLICY_ARGUMENT to HOSTED_H1_SCOPED_POLICY, HOSTED_H1_SCOPE_ARGUMENT to HOSTED_H1_QUALIFICATION_SCOPE,
            "class" to HOSTED_H1_SESSION_CLASS, "acceptanceBuildId" to "fixture-build")
        requireHostedH1Startup(scoped::get)
        for (arguments in listOf(
            scoped + (CONNECT_STORM_ARGUMENT to "1"),
            hosted + (CONNECT_STORM_ARGUMENT to "0"),
            hosted + mapOf(CONNECT_STORM_ARGUMENT to "1", "ioLoopDiagnostic" to "1"),
        )) {
            assertThrows(IllegalArgumentException::class.java) { requireHostedH1Startup(arguments::get) }
        }
    }

    @Test
    fun theScopedQualificationStillRefusesEveryStormVerb() {
        for ((verb, argument) in listOf("storm-sampler" to "start", "storm-reconnect" to "", "free-memory" to "")) {
            assertThrows(IllegalArgumentException::class.java) {
                requireScopedHostedH1Command(HOSTED_H1_SCOPED_POLICY, HOSTED_H1_QUALIFICATION_SCOPE, verb, argument)
            }
        }
    }
}
