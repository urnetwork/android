package com.bringyour.network.acceptance

/** Immutable SDK window counters; unknown reason text is never retained. */
internal class PhysicalPublicWindowSnapshot(
    val targetSize: Long,
    stallReason: String?,
    val providerStateInEvaluation: Long,
    val providerStateEvaluationFailed: Long,
    val providerStateNotAdded: Long,
    val providerStateAdded: Long,
    val providerStateRemoved: Long,
) {
    val stallReason: String? = when (stallReason) {
        "", "evaluating", "platform-unreachable", "providers-unresponsive", "rate-limited", "auth-failing" -> stallReason
        else -> null
    }

    fun statusFields(): Map<String, Any> = buildMap {
        put("targetSize", targetSize)
        stallReason?.let { put("stallReason", it) }
        put("providerStateInEvaluation", providerStateInEvaluation)
        put("providerStateEvaluationFailed", providerStateEvaluationFailed)
        put("providerStateNotAdded", providerStateNotAdded)
        put("providerStateAdded", providerStateAdded)
        put("providerStateRemoved", providerStateRemoved)
    }
}

/**
 * Current SDK window evidence, bracketed around the live-provider read.
 * [vpnRequestStart] is the app's consent-pending flag (MainApplication
 * .vpnRequestStart): it asked Android for VPN consent and has not started.
 */
internal data class PhysicalPublicRouteState(
    val controllerConnected: Boolean,
    val connectEnabled: Boolean,
    val tunnelStarted: Boolean,
    val generationBefore: Long,
    val generationAfter: Long,
    val minSatisfied: Boolean,
    val failed: Boolean,
    val providers: List<PhysicalProviderEvidence>,
    val windowBefore: PhysicalPublicWindowSnapshot? = null,
    val windowAfter: PhysicalPublicWindowSnapshot? = null,
    val vpnRequestStart: Boolean = false,
)

/**
 * The six conditions of public readiness, in their wire order. The wait is
 * ready only when every one holds in one observation; a timeout names those
 * that held in none ([PhysicalPublicReadinessSnapshot.neverTrue]).
 */
internal enum class PhysicalPublicReadinessCondition(val wireValue: String) {
    CONNECTED("connected"),
    TUNNEL_STARTED("tunnel-started"),
    GENERATION("generation"),
    MIN_PROVIDERS("min-providers"),
    NOT_FAILED("not-failed"),
    US_PROVIDERS("us-providers"),
}

/** The conditions one route read satisfies. */
internal fun physicalPublicReadinessConditions(
    state: PhysicalPublicRouteState,
    expectedConnectionGeneration: Long,
    usProvidersValid: Boolean,
): Set<PhysicalPublicReadinessCondition> = buildSet {
    if (state.controllerConnected && state.connectEnabled) add(PhysicalPublicReadinessCondition.CONNECTED)
    if (state.tunnelStarted) add(PhysicalPublicReadinessCondition.TUNNEL_STARTED)
    if (state.generationBefore == expectedConnectionGeneration && state.generationAfter == expectedConnectionGeneration) {
        add(PhysicalPublicReadinessCondition.GENERATION)
    }
    if (state.minSatisfied) add(PhysicalPublicReadinessCondition.MIN_PROVIDERS)
    if (!state.failed) add(PhysicalPublicReadinessCondition.NOT_FAILED)
    if (usProvidersValid) add(PhysicalPublicReadinessCondition.US_PROVIDERS)
}

/**
 * Last successful route read only; no provider identities, list aliases, or
 * history. [neverTrue] is the one summary across the wait's observations: the
 * readiness conditions that held in none of them, in wire order.
 */
internal data class PhysicalPublicReadinessSnapshot(
    val observationIndex: Long,
    val elapsedMillis: Long,
    val expectedConnectionGeneration: Long,
    val generationBefore: Long,
    val generationAfter: Long,
    val controllerConnected: Boolean,
    val connectEnabled: Boolean,
    val tunnelStarted: Boolean,
    val minSatisfied: Boolean,
    val failed: Boolean,
    val providerCount: Int,
    val usProvidersValid: Boolean,
    val windowBefore: PhysicalPublicWindowSnapshot? = null,
    val windowAfter: PhysicalPublicWindowSnapshot? = null,
    val vpnRequestStart: Boolean = false,
    val neverTrue: List<PhysicalPublicReadinessCondition> = emptyList(),
) {
    fun statusFields(): Map<String, Any> = buildMap {
        put("observationIndex", observationIndex)
        put("elapsedMs", elapsedMillis)
        put("expectedConnectionGeneration", expectedConnectionGeneration)
        put("generationBefore", generationBefore)
        put("generationAfter", generationAfter)
        put("controllerConnected", controllerConnected)
        put("connectEnabled", connectEnabled)
        put("tunnelStarted", tunnelStarted)
        put("minSatisfied", minSatisfied)
        put("failed", failed)
        put("providerCount", providerCount)
        put("usProvidersValid", usProvidersValid)
        put("vpnRequestStart", vpnRequestStart)
        put("neverTrue", neverTrue.map { it.wireValue })
        windowBefore?.let { put("windowBefore", it.statusFields()) }
        windowAfter?.let { put("windowAfter", it.statusFields()) }
    }
}

/**
 * The existing public startup budget begins after connect/consent, as before.
 * SDK discovery and its own admission ping run without application traffic.
 * Keep carrier-byte proof after this gate; the egress attempt runs exactly once.
 */
internal fun <T> runPhysicalPublicEgress(
    expectedConnectionGeneration: Long,
    timeoutMillis: Long,
    nowMillis: () -> Long,
    sleepMillis: (Long) -> Unit,
    routeState: () -> PhysicalPublicRouteState,
    egressProof: () -> T,
    canceled: () -> Boolean = { Thread.currentThread().isInterrupted },
): T {
    require(expectedConnectionGeneration > 0) { "public connection generation must be positive" }
    require(timeoutMillis > 0) { "public startup timeout must be positive" }
    val startedAt = nowMillis()
    var lastError: Throwable? = null
    var lastObservation: PhysicalPublicReadinessSnapshot? = null
    var observations = 0L
    // the conditions that held in at least one observation of this wait
    val everTrue = mutableSetOf<PhysicalPublicReadinessCondition>()
    fun checkCanceled() {
        if (canceled()) throw InterruptedException("public startup canceled")
    }
    fun timeout(): Nothing = throw PhysicalWaitTimeout(
        PhysicalWaitStage.PUBLIC_VPN_CONNECTION, timeoutMillis, lastError, lastObservation,
    )
    while (true) {
        checkCanceled()
        if (nowMillis() - startedAt >= timeoutMillis) timeout()
        val ready = try {
            val state = routeState()
            val usProvidersValid = physicalLiveCountry(state.providers) == "US"
            val conditions = physicalPublicReadinessConditions(state, expectedConnectionGeneration, usProvidersValid)
            everTrue += conditions
            lastObservation = PhysicalPublicReadinessSnapshot(
                observationIndex = ++observations,
                elapsedMillis = nowMillis() - startedAt,
                expectedConnectionGeneration = expectedConnectionGeneration,
                generationBefore = state.generationBefore,
                generationAfter = state.generationAfter,
                controllerConnected = state.controllerConnected,
                connectEnabled = state.connectEnabled,
                tunnelStarted = state.tunnelStarted,
                minSatisfied = state.minSatisfied,
                failed = state.failed,
                providerCount = state.providers.size,
                usProvidersValid = usProvidersValid,
                windowBefore = state.windowBefore,
                windowAfter = state.windowAfter,
                vpnRequestStart = state.vpnRequestStart,
                neverTrue = PhysicalPublicReadinessCondition.entries.filter { it !in everTrue },
            )
            conditions.size == PhysicalPublicReadinessCondition.entries.size
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            lastError = error
            false
        }
        checkCanceled()
        val elapsed = nowMillis() - startedAt
        if (elapsed >= timeoutMillis) timeout()
        if (ready) break
        sleepMillis(minOf(100L, timeoutMillis - elapsed))
    }
    checkCanceled()
    // The probe ran once the route was ready: its failure is the app's, with
    // the observation that let it run. Typed failures and cancellation pass.
    return try {
        egressProof()
    } catch (error: InterruptedException) {
        throw error
    } catch (error: PhysicalCommandFailure) {
        throw error
    } catch (error: AssertionError) {
        throw PhysicalEgressProbeFailure(lastObservation, error)
    } catch (error: Exception) {
        throw PhysicalEgressProbeFailure(lastObservation, error)
    }
}
