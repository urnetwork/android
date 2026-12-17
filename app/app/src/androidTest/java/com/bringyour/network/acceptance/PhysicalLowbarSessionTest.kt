package com.bringyour.network.acceptance

import android.content.Intent
import android.net.VpnService
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.bringyour.network.BuildConfig
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginStartupState
import com.bringyour.network.MainActivity
import com.bringyour.network.MainApplication
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.ProvideNetworkMode
import com.bringyour.sdk.ConnectLocation
import com.bringyour.sdk.ConnectLocationId
import com.bringyour.sdk.ConnectViewController
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.MemoryTeardownObservation
import com.bringyour.sdk.PacketStats
import com.bringyour.sdk.PeerViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.WindowStatus
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A long-lived, host-commanded physical-device session for LOWBAR validation.
 *
 * The host installs credentials in the same private acceptance directory used
 * by [MainAcceptanceTest], starts this test once, and then atomically writes
 * `physical-command` records of the form `ID|VERB|ARG`. Keeping one process and
 * one authenticated client alive is important: otherwise every transport or
 * underlay cell would silently measure a fresh process and create another
 * production client. Results contain aggregate counters only; client IDs are
 * retained separately solely so the host can delete the temporary clients.
 */
@RunWith(AndroidJUnit4::class)
class PhysicalLowbarSessionTest {
    @get:Rule(order = 0)
    val logFlush = AcceptanceLogFlushRule(Sdk::flushGlog)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val uiDevice = UiDevice.getInstance(instrumentation)
    private val passwordLoginUi = ComposePasswordLoginUi(compose)
    private val acceptanceDir = File(context.filesDir, "acceptance")
    private val credentialsFile = File(acceptanceDir, "credentials")
    private val commandFile = File(acceptanceDir, "physical-command")
    private val statusFile = File(acceptanceDir, "physical-status")
    private val samplesFile = File(acceptanceDir, "physical-memory.ndjson")
    private val diagnosticsFile = File(acceptanceDir, "physical-diagnostics.ndjson")
    private val summaryFile = File(acceptanceDir, "physical-summary.json")
    private val activeClientFile = File(acceptanceDir, "physical-active-client-id")
    private val activeClientLedger = ActiveClientLedger(File(acceptanceDir, "active-client-ids"))
    private val expectedPeerFile = File(acceptanceDir, "physical-expected-peer-id")
    private val startupGoroutinesFile = File(acceptanceDir, "physical-startup-goroutines.txt")
    private val statusRuntimeFile = File(acceptanceDir, "physical-memory-status.ndjson")
    private val teardownMemoryFile = File(acceptanceDir, "physical-memory-teardown.json")
    private val teardownFallbackFile = File(acceptanceDir, "physical-memory-teardown-incomplete.json")
    private val memorySessionId = UUID.randomUUID().toString()
    private val qualificationScope = InstrumentationRegistry.getArguments().getString(HOSTED_H1_SCOPE_ARGUMENT)
    private val hostedTransportPolicy = InstrumentationRegistry.getArguments().getString(HOSTED_H1_POLICY_ARGUMENT).orEmpty().also {
        requireHostedH1Scope(it, qualificationScope)
    }
    // The connect storm verbs and their fast sampler exist only in a debug
    // unscoped hosted H1 session launched with them.
    private val connectStorm = physicalConnectStormRequested(
        InstrumentationRegistry.getArguments().getString(CONNECT_STORM_ARGUMENT), hostedTransportPolicy, BuildConfig.DEBUG,
    )
    private val stormSamplesFile = File(acceptanceDir, "physical-storm-memory.ndjson")
    private val stormSamplerState = PhysicalStormSamplerState()
    private val stormSamplerStopped = AtomicBoolean(false)
    private val stormSamplerFailed = AtomicBoolean(false)
    @Volatile private var stormSampler: Thread? = null
    // The profiled storm (debug only): the sampler's peak captures, one at a
    // time on their own thread, and the baseline the runner commands.
    private val stormPeakLaunch = physicalStormPeakProfileRequested(
        InstrumentationRegistry.getArguments().getString(STORM_PEAK_PROFILE_ARGUMENT),
        InstrumentationRegistry.getArguments().getString(STORM_PEAK_THRESHOLD_ARGUMENT),
        connectStorm, BuildConfig.DEBUG, BuildConfig.URNETWORK_MEMORY_PROFILE_RATE_BYTES,
    )
    private val stormPeakPolicy = stormPeakLaunch?.let { PhysicalStormPeakCapturePolicy(it.thresholdBytes) }
    private val stormPeakExecutor: ExecutorService? = stormPeakLaunch?.let {
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "physical-storm-peak-capture").apply { isDaemon = true } }
    }
    private val stormPeakInFlight = AtomicBoolean(false)
    private val stormPeakCompleted = AtomicLong()
    private val stormPeakFailed = AtomicLong()
    private val privateRelayOnly = requirePrivateRelayOnly(
        InstrumentationRegistry.getArguments().getString("privateRelayOnly"), hostedTransportPolicy,
    )
    private val acceptanceLaunchId = InstrumentationRegistry.getArguments().getString("acceptanceLaunchId")?.also {
        require(Regex("^[a-f0-9]{32}$").matches(it)) { "invalid acceptanceLaunchId" }
    }
    private val statusRuntimeReadCount = AtomicLong()
    private val statusRuntimePeak = AtomicLong()
    private val statusRuntimeBreaches = AtomicLong()
    private val statusAuxiliaryRuntimePeak = AtomicLong()
    private val statusAuxiliaryRuntimeBreaches = AtomicLong()
    private val statusMaintenanceValueCount = AtomicLong()
    private val diagnosticBatchesProduced = AtomicLong()
    private val diagnosticBatchesFlushed = AtomicLong()
    private val diagnosticRuntimePeak = AtomicLong()
    private val diagnosticRuntimeBreaches = AtomicLong()
    private val diagnosticCommandCount = AtomicLong()
    private val exporterFailed = AtomicBoolean(false)
    private val memoryTeardown = MemoryTeardownState()
    private var activeCommandId = "0"
    private var credentialDiagnostics = false
    private var ioLoopDiagnostics: com.bringyour.sdk.IoLoopDiagnosticSession? = null
    private var ioLoopDiagnosticReceiptName: String? = null
    private var carrierBaseline = emptyMap<String, PhysicalCarrierBytes>()
    private var privateRelayConfigured = false
    private val peerTimingEvidence = PhysicalPeerTimingEvidence()
    private var commandStartedAtMillis = 0L
    private val failureEvidence = PhysicalFailureEvidence()

    @Volatile
    private var phase = "startup"

    private fun waitFor(
        stage: PhysicalWaitStage,
        timeoutMillis: Long = UI_TIMEOUT_MILLIS,
        condition: () -> Boolean,
    ) {
        waitForPhysicalCondition(stage, timeoutMillis, SystemClock::elapsedRealtime, SystemClock::sleep, condition)
    }

    private fun launchLoggedOutApp(application: MainApplication) {
        instrumentation.runOnMainSync {
            application.logout()
            context.startActivity(
                Intent(context, LoginActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                },
            )
        }
    }

    private fun credentialCheckpoint(stage: PhysicalCredentialStage) {
        if (!credentialDiagnostics) return
        PhysicalCredentialDiagnosticRecorder.checkpoint(context, stage)
    }

    private fun loginWithPassword(
        application: MainApplication,
        ledgerFailure: AtomicReference<Throwable?>,
    ) {
        val lines = credentialsFile.readLines()
        check(lines.size == 2 && lines.all { it.isNotBlank() }) {
            "physical credentials were not installed"
        }
        performPasswordLogin(
            ui = passwordLoginUi,
            user = lines[0],
            password = lines[1],
            uiTimeoutMillis = UI_TIMEOUT_MILLIS,
            authTimeoutMillis = AUTH_TIMEOUT_MILLIS,
        )
        val deadline = SystemClock.elapsedRealtime() + AUTH_TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            ledgerFailure.get()?.let { throw it }
            when (val state = application.loginStartupState.value) {
                is LoginStartupState.Failed -> throw LoginStartupFailureException(state)
                is LoginStartupState.LoggedOut -> throw PhysicalLoginLoggedOutException()
                is LoginStartupState.Ready -> {
                    check(application.device != null) { "ready login has no DeviceLocal" }
                    retainActiveClient(state.clientId)
                    instrumentation.runOnMainSync {
                        context.startActivity(
                            Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            },
                        )
                    }
                    return
                }
                else -> Unit
            }
            SystemClock.sleep(100)
        }
        val state = application.loginStartupState.value
        throwLoginStartupTimeout(
            state,
            PhysicalLoginStartupTimeout(state, AUTH_TIMEOUT_MILLIS),
        ) {
            Sdk.writeGoroutineStacks(startupGoroutinesFile.absolutePath)
        }
    }

    private fun retainActiveClient(clientId: String) {
        activeClientLedger.retain(clientId)
        writePrivate(activeClientFile, "$clientId\n")
    }

    private fun peerEgressProbe(): String {
        try {
            // This owner is created only by the existing explicit debug opt-in;
            // its launch/ready receipts are qualificationEligible=false. Never
            // enable VM stack capture in ordinary MEMSTEADY/PERFVAR sessions.
            return EgressProbeRequest.queryPublicIp(
                instrumentation,
                EGRESS_TIMEOUT_MILLIS,
                diagnosticWorkerStacks = ioLoopDiagnostics != null,
            ).also {
                check(it.matches(Regex("[0-9a-fA-F:.]+"))) { "invalid peer egress address" }
            }
        } catch (error: Throwable) {
            runCatching { captureFailure(error, PhysicalFailureOperation.EGRESS_PROBE) }
                .onFailure(error::addSuppressed)
            throw error
        }
    }

    private fun peerEgressProbeWithTrafficProof(device: DeviceLocal): String {
        val before = device.packetStats
        val beforeEgressPackets = before?.remoteEgressPacketCount ?: 0
        val beforeEgressBytes = before?.remoteEgressByteCount ?: 0
        val beforeIngressPackets = before?.remoteIngressPacketCount ?: 0
        val beforeIngressBytes = before?.remoteIngressByteCount ?: 0
        val address = peerEgressProbe()
        waitFor(PhysicalWaitStage.PEER_TRAFFIC_COUNTERS, EGRESS_TIMEOUT_MILLIS) {
            val after = device.packetStats ?: return@waitFor false
            after.remoteEgressPacketCount > beforeEgressPackets &&
                after.remoteEgressByteCount > beforeEgressBytes &&
                after.remoteIngressPacketCount > beforeIngressPackets &&
                after.remoteIngressByteCount > beforeIngressBytes
        }
        return address
    }

    private fun writePrivate(destination: File, text: String) {
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, "${destination.name}.tmp")
        temporary.writeText(text)
        temporary.setReadable(false, false)
        temporary.setWritable(false, false)
        temporary.setReadable(true, true)
        temporary.setWritable(true, true)
        check(!destination.exists() || destination.delete()) {
            "could not replace ${destination.name}"
        }
        check(temporary.renameTo(destination)) {
            "could not publish ${destination.name}"
        }
    }

    /**
     * One DeviceLocal.localRouteNatStats() read as the status and storm row
     * object (PhysicalLocalNatSample), or null without a device or when the
     * read fails.
     */
    private fun localNatFields(device: DeviceLocal?): Map<String, Any>? =
        physicalLocalNatFields(device) { captured ->
            val stats = captured.localRouteNatStats()
            PhysicalLocalNatSample(
                connected = stats.connected, admitted = stats.admitted,
                udpFlows = stats.udpFlowCount, tcpFlows = stats.tcpFlowCount,
                icmpFlows = stats.icmpFlowCount, flows = stats.flowCount,
                udpPeakFlows = stats.udpPeakFlowCount, tcpPeakFlows = stats.tcpPeakFlowCount,
                icmpPeakFlows = stats.icmpPeakFlowCount, peakFlows = stats.peakFlowCount,
                udpFlowRefusals = stats.udpFlowLedgerRefusalCount,
                tcpFlowRefusals = stats.tcpFlowLedgerRefusalCount,
                icmpFlowRefusals = stats.icmpFlowLedgerRefusalCount,
                packetRefusals = stats.packetLedgerRefusalCount,
                parentRefusals = stats.parentLedgerRefusalCount,
                udpEvictions = stats.udpFlowLimitEvictionCount,
                tcpEvictions = stats.tcpFlowLimitEvictionCount,
                icmpEvictions = stats.icmpFlowLimitEvictionCount,
                unadmittedDrops = stats.unadmittedDropPacketCount,
                ledgerUsedBytes = stats.ledgerUsedByteCount, ledgerTotalBytes = stats.ledgerTotalByteCount,
            )
        }

    private fun packetJson(stats: PacketStats?): JSONObject? {
        stats ?: return null
        val result = JSONObject()
            .put("remoteEgressPackets", stats.remoteEgressPacketCount)
            .put("remoteEgressBytes", stats.remoteEgressByteCount)
            .put("remoteIngressPackets", stats.remoteIngressPacketCount)
            .put("remoteIngressBytes", stats.remoteIngressByteCount)
            .put("localEgressPackets", stats.localEgressPacketCount)
            .put("localEgressBytes", stats.localEgressByteCount)
            .put("localIngressPackets", stats.localIngressPacketCount)
            .put("localIngressBytes", stats.localIngressByteCount)
            .put("blockEgressPackets", stats.blockEgressPacketCount)
            .put("blockEgressBytes", stats.blockEgressByteCount)
            .put("blockIngressPackets", stats.blockIngressPacketCount)
            .put("blockIngressBytes", stats.blockIngressByteCount)
        val transports = JSONObject()
        stats.transportStats?.let { list ->
            for (i in 0 until list.len()) {
                val entry = list.get(i) ?: continue
                val transportStats = entry.stats ?: continue
                transports.put(
                    entry.transportType,
                    JSONObject()
                        .put("egressPackets", transportStats.remoteEgressPacketCount)
                        .put("egressBytes", transportStats.remoteEgressByteCount)
                        .put("ingressPackets", transportStats.remoteIngressPacketCount)
                        .put("ingressBytes", transportStats.remoteIngressByteCount),
                )
            }
        }
        return result.put("transports", transports)
    }

    private fun carrierBytes(device: DeviceLocal): Map<String, PhysicalCarrierBytes> = buildMap {
        device.packetStats?.transportStats?.let { transports ->
            for (i in 0 until transports.len()) {
                val entry = transports.get(i) ?: continue
                val stats = entry.stats ?: continue
                put(entry.transportType, PhysicalCarrierBytes(stats.remoteEgressByteCount, stats.remoteIngressByteCount))
            }
        }
    }

    private fun liveProviders(device: DeviceLocal): List<PhysicalProviderEvidence> = buildList {
        val providers = device.connectedProviderLocations
        for (i in 0 until providers.len()) {
            val provider = providers.get(i) ?: continue
            add(PhysicalProviderEvidence(provider.clientId?.idStr.orEmpty(), provider.countryCode, provider.hasLocation))
        }
    }

    /** Copy existing window reads only; no provider identities or extra window queries. */
    private fun publicWindowSnapshot(window: WindowStatus?): PhysicalPublicWindowSnapshot? = window?.let {
        PhysicalPublicWindowSnapshot(
            targetSize = it.targetSize,
            stallReason = it.stallReason,
            providerStateInEvaluation = it.providerStateInEvaluation,
            providerStateEvaluationFailed = it.providerStateEvaluationFailed,
            providerStateNotAdded = it.providerStateNotAdded,
            providerStateAdded = it.providerStateAdded,
            providerStateRemoved = it.providerStateRemoved,
        )
    }

    private fun snapshot(application: MainApplication, startElapsedMs: Long): JSONObject {
        val device = application.device
        val sdk = physicalSnapshotMemoryStats(device, { it.memoryStats }, { Sdk.getMemoryStats() })
        val runtimeReadTime = System.currentTimeMillis()
        val runtimeReadSequence = retainStatusRuntime(
            sdk.totalRuntimeByteCount, sdk.memoryLimitByteCount, sdk.memoryProfileRateByteCount,
            runtimeReadTime, SystemClock.elapsedRealtime() - startElapsedMs,
            memStatsRuntimeBytes = sdk.systemByteCount - sdk.heapReleasedByteCount,
            trimCount = sdk.idleMemoryTrimCount, trimBefore = sdk.lastIdleMemoryTrimBeforeByteCount,
            trimAfter = sdk.lastIdleMemoryTrimAfterByteCount,
        )
        val javaRuntime = Runtime.getRuntime()
        val result = JSONObject()
            .put("type", "sample")
            .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
            .put("pid", Process.myPid())
            .put("sessionId", memorySessionId)
            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
            .put("runtimeReadSequence", runtimeReadSequence)
            .put("teardownObserverId", memoryTeardown.observer?.observerId.orEmpty())
            .put("teardownBeginTimeUnixMs", memoryTeardown.beginTimeUnixMs)
            .put("elapsedMs", SystemClock.elapsedRealtime() - startElapsedMs)
            .put("timeUnixMs", runtimeReadTime)
            .put("phase", phase)
            .put("goHeapLiveBytes", sdk.heapLiveByteCount)
            .put("goHeapGoalBytes", sdk.heapGoalByteCount)
            .put("goRuntimeBytes", sdk.totalRuntimeByteCount)
            .put("goMemoryLimitBytes", sdk.memoryLimitByteCount)
            .put("goHeapAllocBytes", sdk.heapAllocByteCount)
            .put("goHeapSystemBytes", sdk.heapSystemByteCount)
            .put("goHeapInuseBytes", sdk.heapInuseByteCount)
            .put("goHeapIdleBytes", sdk.heapIdleByteCount)
            .put("goHeapReleasedBytes", sdk.heapReleasedByteCount)
            .put(
                "goHeapRetainedBytes",
                maxOf(0L, sdk.heapIdleByteCount - sdk.heapReleasedByteCount),
            )
            .put(
                "goHeapFragmentationBytes",
                maxOf(0L, sdk.heapInuseByteCount - sdk.heapAllocByteCount),
            )
            .put("goHeapObjects", sdk.heapObjectCount)
            .put("goStackInuseBytes", sdk.stackInuseByteCount)
            .put("goMspanInuseBytes", sdk.getMSpanInuseByteCount())
            .put("goMcacheInuseBytes", sdk.getMCacheInuseByteCount())
            .put("goGcSystemBytes", sdk.gcSystemByteCount)
            .put("goOtherSystemBytes", sdk.otherSystemByteCount)
            .put("goProfilingBucketBytes", sdk.profilingBucketByteCount)
            .put("goSystemBytes", sdk.systemByteCount)
            .put("goMemoryProfileRateBytes", sdk.memoryProfileRateByteCount)
            .put("goTotalAllocatedBytes", sdk.totalAllocatedByteCount)
            .put("goMallocCount", sdk.mallocCount)
            .put("goFreeCount", sdk.freeCount)
            .put("goGcCycles", sdk.gcCycleCount)
            .put("goForcedGcCycles", sdk.getForcedGCCycleCount())
            .put("goGcPauseTotalNs", sdk.gcPauseTotalNanoseconds)
            .put("goroutines", sdk.goroutineCount)
            .put("poolTaken", sdk.poolTakenCount)
            .put("poolReturned", sdk.poolReturnedCount)
            .put("poolOutstanding", sdk.poolTakenCount - sdk.poolReturnedCount)
            .put("poolCreated", sdk.poolCreatedCount)
            .put("poolRetained", sdk.poolRetainedCount)
            .put("poolRetainedBytes", sdk.poolRetainedByteCount)
            .put("poolCapacityBytes", sdk.poolCapacityByteCount)
            .put("packetPoolRetained", sdk.packetPoolRetainedCount)
            .put("packetPoolRetainedBytes", sdk.packetPoolRetainedByteCount)
            .put("largeObjectPoolRetained", sdk.largeObjectPoolRetainedCount)
            .put("largeObjectPoolRetainedBytes", sdk.largeObjectPoolRetainedByteCount)
            .put("idleMemoryTrimCount", sdk.idleMemoryTrimCount)
            .put("lastIdleMemoryTrimDroppedBytes", sdk.lastIdleMemoryTrimDroppedByteCount)
            .put("idleMemoryTrimDeferredCount", sdk.idleMemoryTrimDeferredCount)
            .put("idleMemoryTrimBelowTargetCount", sdk.idleMemoryTrimBelowTargetCount)
            .put("idleMemoryTrimCooldownCount", sdk.idleMemoryTrimCooldownCount)
            .put("lastIdleMemoryTrimBeforeBytes", sdk.lastIdleMemoryTrimBeforeByteCount)
            .put("lastIdleMemoryTrimAfterBytes", sdk.lastIdleMemoryTrimAfterByteCount)
            .put("platformTransportBudgetBytes", sdk.platformTransportBudgetTotalByteCount)
            .put("platformTransportBudgetUsedBytes", sdk.platformTransportBudgetUsedByteCount)
            .put("platformTransportBudgetUsedCount", sdk.platformTransportBudgetUsedCount)
            .put("platformTransportBudgetPendingH1Count", sdk.platformTransportBudgetPendingH1Count)
            .put("androidPssKib", Debug.getPss())
            .put("nativeHeapAllocatedBytes", Debug.getNativeHeapAllocatedSize())
            .put("javaHeapUsedBytes", javaRuntime.totalMemory() - javaRuntime.freeMemory())
            .put("javaHeapCommittedBytes", javaRuntime.totalMemory())
            .put("javaHeapMaxBytes", javaRuntime.maxMemory())
            .put("threadCount", File("/proc/self/task").list()?.size ?: -1)
            .put("fdCount", File("/proc/self/fd").list()?.size ?: -1)
        if (device != null) {
            val providers = liveProviders(device)
            val tracked = device.memoryUsed()
            val reliability = device.reliabilityMetrics
            if (privateRelayOnly) {
                result.put("privateRelayOnly", true)
                    .put("explicitAllowDirectOverride", if (privateRelayConfigured) false else JSONObject.NULL)
                    .put("privateRelayConfigured", privateRelayConfigured)
                    .put("clientTransportMode", device.transportSettings?.mode.orEmpty())
                    .put("providerTransportMode", device.providerTransportSettings?.mode.orEmpty())
            }
            result
                .put("connected", device.connectEnabled)
                .put("tunnelStarted", device.tunnelStarted)
                .put("provideEnabled", device.provideEnabled)
                .put("provideMode", device.provideMode)
                // the kill switch off: safety drops go out on the local route
                .put("routeLocal", device.routeLocal)
                .put("countryCode", if (device.connectEnabled) physicalLiveCountry(providers) else "")
                .put("selectedPeerId", physicalSelectedPeer(
                    device.connectLocation?.connectLocationId?.clientId?.idStr, providers, device.connectEnabled,
                ))
                .put("selectedCarrier", physicalSelectedCarriers(carrierBaseline, carrierBytes(device), device.connectEnabled))
                .put("carrierEvidence", "packet-byte-delta-since-connect")
                .put("trackedMemory", JSONObject()
                    .put("targetBytes", tracked.targetByteCount)
                    .put("dnsBytes", tracked.dnsByteCount)
                    .put("clientSendBytes", tracked.clientSendByteCount)
                    .put("clientReceiveBytes", tracked.clientReceiveByteCount)
                    .put("packQueueUsedBytes", tracked.packQueueUsedByteCount)
                    .put("packQueueCapacityBytes", tracked.packQueueCapacityByteCount)
                    .put("providerSendBytes", tracked.providerSendByteCount)
                    .put("providerReceiveBytes", tracked.providerReceiveByteCount)
                    .put("totalBytes", tracked.totalByteCount))
                .put("packets", packetJson(device.packetStats))
                .put("providerPackets", packetJson(device.providerPacketStats))
                .apply {
                    // the device's own evidence of the iOS memory policy (v4 only):
                    // its connect ledger, which only the policy builds
                    if (MainApplication.IOS_MEMORY_POLICY) {
                        put("iosMemoryPolicyLedger", JSONObject()
                            .put("dialLedgerBudgetBytes", tracked.dialLedgerBudgetByteCount)
                            .put("dialLedgerUsedBytes", tracked.dialLedgerUsedByteCount)
                            .put("transferRootBudgetBytes", tracked.transferRootBudgetByteCount))
                    }
                    // the local route's nat: its flows, refusals and the shared nat ledger
                    localNatFields(device)?.let { put(PHYSICAL_LOCAL_NAT_FIELD, JSONObject(it)) }
                }

            val exits = device.exits
            var liveExitCount = 0
            var p2pOnlyExitCount = 0
            var providerDiagnosticsAvailableExitCount = 0
            var providerBuildPublishedExitCount = 0
            var providerSecurityPolicyPublishedExitCount = 0
            var providerBlockIngressPacketCount = 0L
            var providerBlockEgressPacketCount = 0L
            for (i in 0 until exits.len()) {
                val exit = exits.get(i) ?: continue
                if (!exit.done) liveExitCount += 1
                if (!exit.done && exit.p2pOnly) p2pOnlyExitCount += 1
                if (!exit.done && exit.providerDiagnosticsAvailable) {
                    providerDiagnosticsAvailableExitCount += 1
                    if (exit.providerBuildVersion.isNotEmpty()) {
                        providerBuildPublishedExitCount += 1
                    }
                    if (exit.providerSecurityPolicyHash.isNotEmpty()) {
                        providerSecurityPolicyPublishedExitCount += 1
                    }
                    providerBlockIngressPacketCount += exit.providerBlockIngressPacketCount
                    providerBlockEgressPacketCount += exit.providerBlockEgressPacketCount
                }
            }
            result
                .put("liveExitCount", liveExitCount)
                .put("p2pOnlyExitCount", p2pOnlyExitCount)
                .put(
                    "providerDiagnosticsAvailableExitCount",
                    providerDiagnosticsAvailableExitCount,
                )
                .put("providerBuildPublishedExitCount", providerBuildPublishedExitCount)
                .put(
                    "providerSecurityPolicyPublishedExitCount",
                    providerSecurityPolicyPublishedExitCount,
                )
                .put("remoteProviderBlockIngressPackets", providerBlockIngressPacketCount)
                .put("remoteProviderBlockEgressPackets", providerBlockEgressPacketCount)
                .put(
                    "affinityPerformanceSamples",
                    reliability.affinityPerformanceSamples,
                )
                .put(
                    "affinityPerformanceDonorBypasses",
                    reliability.affinityPerformanceDonorBypasses,
                )
                .put(
                    "affinityPerformanceCandidatesFiltered",
                    reliability.affinityPerformanceCandidatesFiltered,
                )
                .put("transportMode", device.transportSettings?.mode)
                .put("autoDegraded", device.transportStatus?.autoDegraded)
                .put("autoConstraint", device.transportStatus?.autoConstraint)
        }
        return result
    }

    private fun primitiveSample(
        sample: JSONObject,
        startUnixMs: Long,
        schema: Int,
        dropped: Long,
    ): JSONObject {
        check(schema == 13 && dropped >= 0) { "physical-memory-batch-invalid" }
        for (field in listOf("unix_millis", "go_total_bytes", "go_limit_bytes", "memory_profile_rate_bytes")) {
            physicalMemoryLong(sample.opt(field))
        }
        return JSONObject()
        .put("type", "sample")
        .put("sessionId", memorySessionId)
        .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
        .put("pid", Process.myPid())
        .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
        .put("samplerSchema", schema)
        .put("samplerDropped", dropped)
        .put("elapsedMs", maxOf(0L, sample.optLong("unix_millis") - startUnixMs))
        .put("timeUnixMs", sample.optLong("unix_millis"))
        .put("phase", phase)
        .put("goHeapLiveBytes", sample.optLong("go_live_bytes"))
        .put("goHeapGoalBytes", sample.optLong("go_goal_bytes"))
        .put("goRuntimeBytes", sample.optLong("go_total_bytes"))
        .put("goMemoryLimitBytes", sample.optLong("go_limit_bytes"))
        .put("goHeapAllocBytes", sample.optLong("go_heap_alloc_bytes"))
        .put("goHeapFragmentationBytes", sample.optLong("go_heap_unused_bytes"))
        .put("goHeapRetainedBytes", sample.optLong("go_heap_free_bytes"))
        .put("goStackInuseBytes", sample.optLong("go_stack_inuse_bytes"))
        .put("goTotalAllocatedBytes", sample.optLong("total_allocated_bytes"))
        .put("goProfilingBucketBytes", sample.optLong("profiling_bucket_bytes"))
        .put("goMemoryProfileRateBytes", sample.optLong("memory_profile_rate_bytes"))
        .put("goGcCycles", sample.optLong("gc_cycles"))
        .put("goForcedGcCycles", sample.optLong("forced_gc"))
        .put("goroutines", sample.optLong("goroutines"))
        .put("poolOutstanding", sample.optLong("pool_outstanding"))
        .put("packetPoolOutstandingBytes", sample.optLong("packet_pool_outstanding_bytes"))
        .put("deviceTunEgressOutstandingBytes", sample.optLong("device_tun_egress_outstanding_bytes"))
        .put("poolRetainedBytes", sample.optLong("pool_retained_bytes"))
        .put("packetPoolRetainedBytes", sample.optLong("packet_pool_retained_bytes"))
        .put("largeObjectPoolRetainedBytes", sample.optLong("large_object_pool_retained_bytes"))
        .put("poolCapacityBytes", sample.optLong("pool_capacity_bytes"))
        .put("packetPressureDropCount", sample.optLong("packet_pressure_drops"))
        .put("packetPressureDropBytes", sample.optLong("packet_pressure_drop_bytes"))
        .put("packetPressureH1AckAdmitCount", sample.optLong("packet_pressure_h1_ack_admits"))
        .put("packetPressureAckDropCount", sample.optLong("packet_pressure_ack_drops"))
        .put("packetPressureOtherDropCount", sample.optLong("packet_pressure_other_drops"))
        .put("trackedMemoryBytes", sample.optLong("device_tracked_bytes"))
        .put("resendQueueUsedBytes", sample.optLong("resend_queue_used_bytes"))
        .put("resendQueueCapacityBytes", sample.optLong("resend_queue_capacity_bytes"))
        .put("receiveQueueUsedBytes", sample.optLong("receive_queue_used_bytes"))
        .put("receiveQueueCapacityBytes", sample.optLong("receive_queue_capacity_bytes"))
        .put("packQueueUsedBytes", sample.optLong("pack_queue_used_bytes"))
        .put("packQueueCapacityBytes", sample.optLong("pack_queue_capacity_bytes"))
        .put("qualityClientCount", sample.optLong("quality_clients"))
        .put("speedClientCount", sample.optLong("speed_clients"))
        .put("flowCount", sample.optLong("flows"))
        .put("packHandoffDropCount", sample.optLong("pack_handoff_drops"))
        .put("packHandoffDropBytes", sample.optLong("pack_handoff_drop_bytes"))
        .put("packHandoffWaitCount", sample.optLong("pack_handoff_waits"))
        .put("packHandoffWaitSuccessCount", sample.optLong("pack_handoff_wait_successes"))
        .put("packHandoffMaxCount", sample.optLong("pack_handoff_max_count"))
        .put("packHandoffMaxBytes", sample.optLong("pack_handoff_max_bytes"))
        .put("packHandoffSaturationCount", sample.optLong("pack_handoff_saturations"))
        .put("packHandoffDepthGrowCount", sample.optLong("pack_handoff_depth_grows"))
        .put("packHandoffDeepenedFlowCount", sample.optLong("pack_handoff_deepened_flows"))
        .put("packHandoffAdaptiveMaxDepth", sample.optLong("pack_handoff_adaptive_max_depth"))
        .put("packHandoffAdaptiveMaxBytes", sample.optLong("pack_handoff_adaptive_max_bytes"))
        .put("ackHandoffDropCount", sample.optLong("ack_handoff_drops"))
        .put("ackHandoffQueueFullDropCount", sample.optLong("ack_handoff_queue_full_drops"))
        .put("ackHandoffMissCount", sample.optLong("ack_handoff_misses"))
        .put("ackHandoffWaitCount", sample.optLong("ack_handoff_waits"))
        .put("ackHandoffWaitSuccessCount", sample.optLong("ack_handoff_wait_successes"))
        .put("ackRouteWriteCount", sample.optLong("ack_route_writes"))
        .put("ackRoutePriorityWriteCount", sample.optLong("ack_route_priority_writes"))
        .put("ackRouteWriteBlockedCount", sample.optLong("ack_route_write_blocks"))
        .put("ackRouteWriteErrorCount", sample.optLong("ack_route_write_errors"))
        .put("ackRouteWriteWaitNanos", sample.optLong("ack_route_write_wait_nanos"))
        .put("ackRouteWriteMaxWaitNanos", sample.optLong("ack_route_write_max_wait_nanos"))
        .put("initialWriteCount", sample.optLong("initial_writes"))
        .put("initialFrameCount", sample.optLong("initial_frames"))
        .put("initialMessageBytes", sample.optLong("initial_message_bytes"))
        .put("timeoutResendWriteCount", sample.optLong("timeout_resend_writes"))
        .put("ackPendingResendPreemptCount", sample.optLong("ack_pending_resend_preempts"))
        .put("carrierChangeWriteCount", sample.optLong("carrier_change_writes"))
        .put("selectiveGapWriteCount", sample.optLong("selective_gap_writes"))
        .put("ackTailProbeWriteCount", sample.optLong("ack_tail_probe_writes"))
        .put("cumulativeProbeWriteCount", sample.optLong("cumulative_probe_writes"))
        .put("recoveryWriteErrorCount", sample.optLong("recovery_write_errors"))
        .put(
            "platformH1ReceiveQueueDropCount",
            sample.optLong("platform_h1_receive_queue_drops"),
        )
        .put(
            "platformH1ReceiveQueueDropBytes",
            sample.optLong("platform_h1_receive_queue_drop_bytes"),
        )
        .put(
            "platformH1ReceiveBackpressureCount",
            sample.optLong("platform_h1_receive_backpressure"),
        )
        .put(
            "platformH1ReceiveBackpressureBytes",
            sample.optLong("platform_h1_receive_backpressure_bytes"),
        )
        .put("providerPackHandoffDropCount", sample.optLong("provider_pack_handoff_drops"))
        .put("providerPackHandoffDropBytes", sample.optLong("provider_pack_handoff_drop_bytes"))
        .put("providerPackHandoffWaitCount", sample.optLong("provider_pack_handoff_waits"))
        .put(
            "providerPackHandoffWaitSuccessCount",
            sample.optLong("provider_pack_handoff_wait_successes"),
        )
        .put("providerPackHandoffMaxCount", sample.optLong("provider_pack_handoff_max_count"))
        .put("providerPackHandoffMaxBytes", sample.optLong("provider_pack_handoff_max_bytes"))
        .put("providerAckRouteWriteCount", sample.optLong("provider_ack_route_writes"))
        .put(
            "providerAckRouteWriteBlockedCount",
            sample.optLong("provider_ack_route_write_blocks"),
        )
        .put("providerAckRouteWriteErrorCount", sample.optLong("provider_ack_route_write_errors"))
        .put("providerAckRouteWriteWaitNanos", sample.optLong("provider_ack_route_write_wait_nanos"))
        .put(
            "providerAckRouteWriteMaxWaitNanos",
            sample.optLong("provider_ack_route_write_max_wait_nanos"),
        )
        .put("providerInitialWriteCount", sample.optLong("provider_initial_writes"))
        .put("providerInitialFrameCount", sample.optLong("provider_initial_frames"))
        .put("providerInitialMessageBytes", sample.optLong("provider_initial_message_bytes"))
        .put("providerTimeoutResendWriteCount", sample.optLong("provider_timeout_resend_writes"))
        .put(
            "providerAckPendingResendPreemptCount",
            sample.optLong("provider_ack_pending_resend_preempts"),
        )
        .put("providerCarrierChangeWriteCount", sample.optLong("provider_carrier_change_writes"))
        .put("providerSelectiveGapWriteCount", sample.optLong("provider_selective_gap_writes"))
        .put("providerAckTailProbeWriteCount", sample.optLong("provider_ack_tail_probe_writes"))
        .put("providerCumulativeProbeWriteCount", sample.optLong("provider_cumulative_probe_writes"))
        .put("providerRecoveryWriteErrorCount", sample.optLong("provider_recovery_write_errors"))
        .put("platformTransportBudgetUsedBytes", sample.optLong("transport_budget_used_bytes"))
        .put("platformTransportBudgetUsedCount", sample.optLong("transport_budget_used_count"))
        .put("platformTransportBudgetPendingH1Count", sample.optLong("transport_budget_pending_h1"))
        .put("idleMemoryTrimCount", physicalMemoryLong(sample.opt("idle_reclaims")))
        .put("idleMemoryTrimDeferredCount", sample.optLong("idle_reclaim_deferred"))
        .put("idleMemoryTrimBelowTargetCount", sample.optLong("idle_reclaim_below_target"))
        .put("idleMemoryTrimCooldownCount", sample.optLong("idle_reclaim_cooldown"))
        .put("lastIdleMemoryTrimBeforeBytes", physicalMemoryLong(sample.opt("last_idle_reclaim_before_bytes")))
        .put("lastIdleMemoryTrimAfterBytes", physicalMemoryLong(sample.opt("last_idle_reclaim_after_bytes")))
        .put("physicalFootprintBytes", sample.optLong("physical_bytes"))
        .put("physicalFootprintPeakBytes", sample.optLong("physical_peak_bytes"))
        .put("physicalPressureSignalCount", sample.optLong("physical_pressure_signals"))
        // These Android host gauges are sampled only when a new bounded Go
        // sample is drained (normally every 15 seconds), so the measurement
        // no longer constructs SDK status/exits/list graphs once per second.
        .put("androidPssKib", Debug.getPss())
        .put("nativeHeapAllocatedBytes", Debug.getNativeHeapAllocatedSize())
        .put("javaHeapUsedBytes", Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() })
        .put("threadCount", File("/proc/self/task").list()?.size ?: -1)
        .put("fdCount", File("/proc/self/fd").list()?.size ?: -1)
    }

    private class SampleSummary {
        val count = AtomicLong()
        val thresholdBreaches = AtomicLong()
        val peakGoRuntimeBytes = AtomicLong()
        val auxiliaryRuntimePeak = AtomicLong()
        val auxiliaryRuntimeBreaches = AtomicLong()
        val maintenanceValueCount = AtomicLong()
        val peakGoHeapLiveBytes = AtomicLong()
        val peakAndroidPssKib = AtomicLong()
        val peakGoroutines = AtomicLong()
        val peakPoolOutstanding = AtomicLong()
        val peakPacketPoolOutstandingBytes = AtomicLong()
        val peakDeviceTunEgressOutstandingBytes = AtomicLong()
        val peakPacketPoolRetainedBytes = AtomicLong()
        val peakLargeObjectPoolRetainedBytes = AtomicLong()
        val peakPackQueueUsedBytes = AtomicLong()
        val packQueueCapacityBytes = AtomicLong()
        val peakReceiveQueueUsedBytes = AtomicLong()
        val receiveQueueCapacityBytes = AtomicLong()
        val packetPressureDropCount = AtomicLong()
        val ackRoutePriorityWriteCount = AtomicLong()
        val platformH1ReceiveQueueDropCount = AtomicLong()
        val platformH1ReceiveBackpressureCount = AtomicLong()

        fun observe(sample: JSONObject) {
            count.incrementAndGet()
            updateMax(peakGoRuntimeBytes, sample.optLong("goRuntimeBytes"))
            for (field in listOf("lastIdleMemoryTrimBeforeBytes", "lastIdleMemoryTrimAfterBytes")) {
                val bytes = physicalMemoryLong(sample.opt(field))
                if (sample.optLong("idleMemoryTrimCount") > 0 || bytes > 0) maintenanceValueCount.incrementAndGet()
                updateMax(auxiliaryRuntimePeak, bytes)
                if (bytes > GO_RUNTIME_SPIKE_BYTES) auxiliaryRuntimeBreaches.incrementAndGet()
            }
            updateMax(peakGoHeapLiveBytes, sample.optLong("goHeapLiveBytes"))
            updateMax(peakAndroidPssKib, sample.optLong("androidPssKib"))
            updateMax(peakGoroutines, sample.optLong("goroutines"))
            updateMax(peakPoolOutstanding, sample.optLong("poolOutstanding"))
            updateMax(
                peakPacketPoolOutstandingBytes,
                sample.optLong("packetPoolOutstandingBytes"),
            )
            updateMax(
                peakDeviceTunEgressOutstandingBytes,
                sample.optLong("deviceTunEgressOutstandingBytes"),
            )
            updateMax(peakPacketPoolRetainedBytes, sample.optLong("packetPoolRetainedBytes"))
            updateMax(
                peakLargeObjectPoolRetainedBytes,
                sample.optLong("largeObjectPoolRetainedBytes"),
            )
            updateMax(peakPackQueueUsedBytes, sample.optLong("packQueueUsedBytes"))
            updateMax(packQueueCapacityBytes, sample.optLong("packQueueCapacityBytes"))
            updateMax(peakReceiveQueueUsedBytes, sample.optLong("receiveQueueUsedBytes"))
            updateMax(receiveQueueCapacityBytes, sample.optLong("receiveQueueCapacityBytes"))
            updateMax(packetPressureDropCount, sample.optLong("packetPressureDropCount"))
            updateMax(
                ackRoutePriorityWriteCount,
                sample.optLong("ackRoutePriorityWriteCount"),
            )
            updateMax(
                platformH1ReceiveQueueDropCount,
                sample.optLong("platformH1ReceiveQueueDropCount"),
            )
            updateMax(
                platformH1ReceiveBackpressureCount,
                sample.optLong("platformH1ReceiveBackpressureCount"),
            )
            if (sample.optLong("goRuntimeBytes") > GO_RUNTIME_SPIKE_BYTES) {
                thresholdBreaches.incrementAndGet()
            }
        }

        fun json(): JSONObject = JSONObject()
            .put("sampleCount", count.get())
            .put("goRuntimeThresholdBytes", GO_RUNTIME_SPIKE_BYTES)
            .put("goRuntimeThresholdBreachCount", thresholdBreaches.get())
            .put("peakGoRuntimeBytes", peakGoRuntimeBytes.get())
            .put("peakGoHeapLiveBytes", peakGoHeapLiveBytes.get())
            .put("peakAndroidPssKib", peakAndroidPssKib.get())
            .put("peakGoroutines", peakGoroutines.get())
            .put("peakPoolOutstanding", peakPoolOutstanding.get())
            .put("peakPacketPoolOutstandingBytes", peakPacketPoolOutstandingBytes.get())
            .put("peakDeviceTunEgressOutstandingBytes", peakDeviceTunEgressOutstandingBytes.get())
            .put("peakPacketPoolRetainedBytes", peakPacketPoolRetainedBytes.get())
            .put("peakLargeObjectPoolRetainedBytes", peakLargeObjectPoolRetainedBytes.get())
            .put("peakPackQueueUsedBytes", peakPackQueueUsedBytes.get())
            .put("packQueueCapacityBytes", packQueueCapacityBytes.get())
            .put("peakReceiveQueueUsedBytes", peakReceiveQueueUsedBytes.get())
            .put("receiveQueueCapacityBytes", receiveQueueCapacityBytes.get())
            .put("packetPressureDropCount", packetPressureDropCount.get())
            .put("ackRoutePriorityWriteCount", ackRoutePriorityWriteCount.get())
            .put("platformH1ReceiveQueueDropCount", platformH1ReceiveQueueDropCount.get())
            .put(
                "platformH1ReceiveBackpressureCount",
                platformH1ReceiveBackpressureCount.get(),
            )

        private fun updateMax(target: AtomicLong, value: Long) {
            var current = target.get()
            while (current < value && !target.compareAndSet(current, value)) {
                current = target.get()
            }
        }
    }

    private fun startSampler(
        application: MainApplication,
        startElapsedMs: Long,
        startUnixMs: Long,
        stopped: AtomicBoolean,
        summary: SampleSummary,
    ) = thread(name = "physical-lowbar-memory", isDaemon = true) {
        retainPhysicalMemoryExporterFailure(exporterFailed) {
        FileOutputStream(samplesFile, false).bufferedWriter().use { writer ->
            FileOutputStream(diagnosticsFile, false).bufferedWriter().use { diagnostics ->
                var nextSample = SystemClock.elapsedRealtime()
                while (!stopped.get()) {
                    val records = runCatching {
                        val device = checkNotNull(application.device)
                        // One SDK batch owns its timestamp and atomic root/child
                        // snapshots. Never reconstruct its budget graph in Kotlin.
                        val batch = device.transferDiagnosticSnapshotJson()
                        val sequence = diagnosticBatchesProduced.incrementAndGet()
                        val parts = batch.lineSequence().filter { it.isNotBlank() }.map { JSONObject(it) }.toList()
                        check(parts.count { it.optString("part") == "memory" } == 1) { "physical-diagnostic-runtime-missing" }
                        for (record in parts) {
                            if (record.optString("part") == "memory") {
                                val bytes = physicalMemoryLong(record.opt("go_total_bytes"))
                                physicalMemoryLong(record.opt("go_limit_bytes"))
                                physicalMemoryLong(record.opt("memory_profile_rate_bytes"))
                                diagnosticRuntimePeak.updateAndGet { current -> maxOf(current, bytes) }
                                if (bytes > GO_RUNTIME_SPIKE_BYTES) diagnosticRuntimeBreaches.incrementAndGet()
                            }
                            record.put("diagnosticBatchSequence", sequence).put("pid", Process.myPid())
                                .put("sessionId", memorySessionId).put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
                                .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME).put("phase", phase)
                            diagnostics.append(record.toString()).append('\n')
                        }
                        diagnostics.flush()
                        diagnosticBatchesFlushed.incrementAndGet()
                        takePrimitiveSamples(device, startUnixMs)
                    }.getOrElse { error ->
                        exporterFailed.set(true)
                        listOf(
                            JSONObject()
                                .put("type", "sample-error")
                                .put("elapsedMs", SystemClock.elapsedRealtime() - startElapsedMs)
                                .put("timeUnixMs", System.currentTimeMillis())
                                .put("phase", phase)
                                .put("errorType", error.javaClass.simpleName),
                        )
                    }
                    for (record in records) {
                        if (record.optString("type") == "sample") summary.observe(record)
                        writer.append(record.toString()).append('\n')
                    }
                    if (records.isNotEmpty()) writer.flush()
                    nextSample += SAMPLE_INTERVAL_MILLIS
                    val sleepMillis = nextSample - SystemClock.elapsedRealtime()
                    if (sleepMillis > 0) SystemClock.sleep(sleepMillis)
                }
            }
        }
        }
    }

    private fun status(
        id: String,
        state: String,
        application: MainApplication,
        startElapsedMs: Long,
        extra: JSONObject = JSONObject(),
        statusPhase: String = phase,
    ) {
        val value = runCatching { snapshot(application, startElapsedMs) }.getOrElse { error ->
            JSONObject()
                .put("elapsedMs", SystemClock.elapsedRealtime() - startElapsedMs)
                .put("timeUnixMs", System.currentTimeMillis())
                .put("phase", phase)
                .put("pid", Process.myPid())
                .put("snapshotErrorType", error.javaClass.simpleName)
        }
            .put("type", "status")
            .put("phase", statusPhase)
            .put("launchId", acceptanceLaunchId)
            .put("sessionId", memorySessionId)
            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
            .put("hostedTransportPolicy", hostedTransportPolicy)
            .apply {
                if (hostedTransportPolicy == HOSTED_H1_SCOPED_POLICY) {
                    put("qualificationScope", qualificationScope)
                    put("scopedQualificationEligible", true)
                    put("qualificationEligible", false)
                }
            }
            .apply { application.device?.networkSpace?.let { put("apiAltEnabled", it.apiAltEnabled) } }
            .put("commandId", id)
            .put("commandSequence", peerTimingEvidence.commandSequence)
            .apply { if (ioLoopDiagnostics != null) put("ioLoopDiagnosticEnabled", true) }
            .apply { if (connectStorm) put("connectStorm", true) }
            // present only when the debug v4 profile runs the iOS memory policy
            .apply { if (MainApplication.IOS_MEMORY_POLICY) put("iosMemoryPolicy", true) }
            // the iOS policy's memory brake, its state and transitions, from the sdk
            .apply {
                if (MainApplication.IOS_MEMORY_POLICY) {
                    application.device?.let { device ->
                        runCatching { JSONObject(device.memoryBrakeJson()) }.getOrNull()?.let { put("memoryBrake", it) }
                    }
                }
            }
            .apply { stormPeakPolicy?.let { put("stormPeakProfile", JSONObject(physicalJsonText(stormPeakStatusFields(it)))) } }
            // every profile's runtime starts goroutines at the minimum stack (the sdk links
            // adaptivestackstart=0 into every mobile library), so the adaptive stack start is off
            .put("adaptiveStackStart", !MainApplication.MINIMUM_STACK_START)
            // the GODEBUG this process was started with: a runner that launches the
            // app through the debuggable wrap property (wrap.<package>) sets it, so
            // the Go runtime read it at its start; absent for a zygote-forked process
            .apply { System.getenv("GODEBUG")?.let { put("goDebugEnvironment", it) } }
            .put("state", state)
            .put("extra", extra)
        val timingStatus = peerTimingEvidence.snapshot(
            SystemClock.elapsedRealtime(),
            when (state) { "complete" -> true; "error" -> false; else -> null },
        )
        timingStatus.current?.let { value.put("peerConnectTiming", JSONObject(it)) }
        timingStatus.lastConnect?.let {
            value.put("lastPeerConnect", JSONObject()
                .put("commandSequence", it.commandSequence)
                .put("successful", it.successful)
                .put("timing", it.timing?.let { timing -> JSONObject(timing) } ?: JSONObject.NULL))
        }
        val encoded = "${value}\n"
        if (extra.has("pacingJson")) {
            check(encoded.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "pacing command receipt exceeds bound" }
        }
        writePrivate(statusFile, encoded)
    }

    /** Preserve the first observation of this exact failure before owned cleanup. */
    private fun captureFailure(
        error: Throwable,
        operation: PhysicalFailureOperation? = null,
    ): PhysicalFailureSnapshot {
        val elapsedRealtimeMs = SystemClock.elapsedRealtime()
        return failureEvidence.capture(
            error = error,
            phase = phase,
            timeUnixMs = System.currentTimeMillis(),
            elapsedRealtimeMs = elapsedRealtimeMs,
            commandElapsedMs = commandStartedAtMillis.takeIf { it > 0 }?.let { elapsedRealtimeMs - it },
            operation = operation,
        )
    }

    private fun failureStatus(
        id: String,
        application: MainApplication,
        startElapsedMs: Long,
        failure: PhysicalFailureSnapshot,
        cleanupOnly: Boolean = false,
    ) {
        val extra = JSONObject(failure.statusFields())
        if (cleanupOnly) extra.put("cleanupOnly", true)
        status(id, "error", application, startElapsedMs, extra, failure.phase)
    }

    /**
     * The storm stream: one existing runtime read every 250 ms, tagged with the
     * current phase, in its own file. It never enters the primary memory stream,
     * its counts or the teardown replay.
     */
    private fun startStormSampler(application: MainApplication, startElapsedMs: Long) {
        stormSamplerState.start()
        stormSampler = thread(name = "physical-storm-memory", isDaemon = true) {
            runCatching {
                FileOutputStream(stormSamplesFile, false).bufferedWriter().use { writer ->
                    var sequence = 0L
                    var nextSample = SystemClock.elapsedRealtime()
                    while (!stormSamplerStopped.get()) {
                        val stats = Sdk.getMemoryStats()
                        val device = application.device
                        sequence += 1
                        val row = JSONObject()
                            .put("type", "storm-sample").put("sequence", sequence)
                            .put("elapsedMs", SystemClock.elapsedRealtime() - startElapsedMs)
                            .put("timeUnixMs", System.currentTimeMillis()).put("phase", phase)
                            .put("pid", Process.myPid()).put("sessionId", memorySessionId)
                            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
                            .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
                            .put("goRuntimeBytes", stats.totalRuntimeByteCount)
                            .put("goroutines", stats.goroutineCount)
                            .put("goStackStartingBytes", stats.stackStartingByteCount)
                            .put("goMemoryLimitBytes", stats.memoryLimitByteCount)
                            .put("connected", device?.connectEnabled == true)
                            .put("tunnelStarted", device?.tunnelStarted == true)
                        if (MainApplication.IOS_MEMORY_POLICY && device != null) {
                            runCatching { device.memoryBrakeState() }.getOrNull()?.let { row.put("brakeState", it) }
                        }
                        localNatFields(device)?.let { row.put(PHYSICAL_LOCAL_NAT_FIELD, JSONObject(it)) }
                        writer.append(row.toString()).append('\n')
                        writer.flush()
                        stormPeakPolicy?.observe(stats.totalRuntimeByteCount, row.getLong("elapsedMs"), stormPeakInFlight.get())
                            ?.let { decision -> submitStormPeakCapture(application, startElapsedMs, decision, row.getString("phase")) }
                        nextSample += STORM_SAMPLE_INTERVAL_MILLIS
                        val sleepMillis = nextSample - SystemClock.elapsedRealtime()
                        if (sleepMillis > 0) SystemClock.sleep(sleepMillis)
                    }
                }
            }.onFailure { stormSamplerFailed.set(true) }
        }
    }

    private fun stopStormSampler() {
        stormSamplerState.stop()
        stormSamplerStopped.set(true)
        val sampler = checkNotNull(stormSampler) { "storm sampler is not running" }
        sampler.join(5_000)
        check(!sampler.isAlive) { "storm sampler did not join" }
        check(!stormSamplerFailed.get()) { "storm sampler failed" }
        // a capture the sampler started completes before the runner pulls
        drainStormPeakCaptures()
    }

    private fun stormPeakStatusFields(policy: PhysicalStormPeakCapturePolicy): Map<String, Any?> =
        policy.statusFields() + mapOf(
            "profileRateBytes" to STORM_PEAK_PROFILE_RATE_BYTES,
            "capturesInFlight" to stormPeakInFlight.get(),
            "capturesCompleted" to stormPeakCompleted.get(),
            "captureFailures" to stormPeakFailed.get(),
            "index" to STORM_PEAK_INDEX_NAME,
        )

    /** The sdk's reads for one capture, on the capture thread. */
    private fun stormPeakCapturer(application: MainApplication, startElapsedMs: Long): PhysicalStormPeakCapturer {
        val reads = object : PhysicalStormPeakReads {
            override fun elapsedMs(): Long = SystemClock.elapsedRealtime() - startElapsedMs
            override fun unixMs(): Long = System.currentTimeMillis()
            override fun runtimeBytes(): Long = Sdk.getTotalRuntimeByteCount()
            override fun memoryClassesJson(): String = Sdk.memoryClassesJsonForDiag()
            override fun memStats(): Map<String, Long> {
                val stats = Sdk.getMemoryStats()
                return linkedMapOf(
                    "totalRuntimeBytes" to stats.totalRuntimeByteCount, "heapLiveBytes" to stats.heapLiveByteCount,
                    "heapGoalBytes" to stats.heapGoalByteCount, "memoryLimitBytes" to stats.memoryLimitByteCount,
                    "heapAllocBytes" to stats.heapAllocByteCount, "heapSystemBytes" to stats.heapSystemByteCount,
                    "heapInuseBytes" to stats.heapInuseByteCount, "heapIdleBytes" to stats.heapIdleByteCount,
                    "heapReleasedBytes" to stats.heapReleasedByteCount, "heapObjects" to stats.heapObjectCount,
                    "stackInuseBytes" to stats.stackInuseByteCount, "stackStartingBytes" to stats.stackStartingByteCount,
                    "mspanInuseBytes" to stats.getMSpanInuseByteCount(), "mcacheInuseBytes" to stats.getMCacheInuseByteCount(),
                    "gcSystemBytes" to stats.gcSystemByteCount, "otherSystemBytes" to stats.otherSystemByteCount,
                    "profilingBucketBytes" to stats.profilingBucketByteCount, "systemBytes" to stats.systemByteCount,
                    "memoryProfileRateBytes" to stats.memoryProfileRateByteCount, "goroutines" to stats.goroutineCount.toLong(),
                    "gcCycles" to stats.gcCycleCount, "forcedGcCycles" to stats.getForcedGCCycleCount(),
                    "poolRetainedBytes" to stats.poolRetainedByteCount, "poolCapacityBytes" to stats.poolCapacityByteCount,
                )
            }
            override fun ledger(): Map<String, Any?>? {
                val usage = application.device?.memoryUsed() ?: return null
                return linkedMapOf(
                    "targetBytes" to usage.targetByteCount, "totalBytes" to usage.totalByteCount, "dnsBytes" to usage.dnsByteCount,
                    "transferRootBudgetBytes" to usage.transferRootBudgetByteCount,
                    "transferRootUsedBytes" to usage.transferRootUsedByteCount,
                    "transferRootReservedBytes" to usage.transferRootReservedByteCount,
                    "transferRootReleasedBytes" to usage.transferRootReleasedByteCount,
                    "dialLedgerBudgetBytes" to usage.dialLedgerBudgetByteCount,
                    "dialLedgerUsedBytes" to usage.dialLedgerUsedByteCount,
                    "dialLedgerResponseBodyOverflowBytes" to usage.dialLedgerResponseBodyOverflowByteCount,
                    "clientTransferBudgetBytes" to usage.clientTransferBudgetByteCount,
                    "clientTransferUsedBytes" to usage.clientTransferUsedByteCount,
                    "providerTransferBudgetBytes" to usage.providerTransferBudgetByteCount,
                    "providerTransferUsedBytes" to usage.providerTransferUsedByteCount,
                    "natBudgetBytes" to usage.natBudgetByteCount, "natUsedBytes" to usage.natUsedByteCount,
                    "clientSendBytes" to usage.clientSendByteCount, "clientReceiveBytes" to usage.clientReceiveByteCount,
                    "packQueueUsedBytes" to usage.packQueueUsedByteCount, "packQueueCapacityBytes" to usage.packQueueCapacityByteCount,
                    "platformTransportBudgetBytes" to usage.platformTransportBudgetByteCount,
                    "platformTransportUsedBytes" to usage.platformTransportUsedByteCount,
                    "platformTransportUsedCount" to usage.platformTransportUsedCount.toLong(),
                    "platformTransportPendingH1Count" to usage.platformTransportPendingH1Count.toLong(),
                    PHYSICAL_LOCAL_NAT_FIELD to localNatFields(application.device),
                )
            }
            override fun brakeJson(): String? = application.device?.memoryBrakeJson()
            override fun writeGoroutineProfile(path: String) = Sdk.writeGoroutineProfile(path)
            override fun writeHeapProfile(path: String) = Sdk.writeHeapProfile(path)
        }
        val identity = linkedMapOf<String, Any?>(
            "sessionId" to memorySessionId, "pid" to Process.myPid().toLong(),
            "buildId" to BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID, "memoryProfile" to MainApplication.MEMORY_PROFILE_NAME,
            "goMemoryProfileRateBytes" to Sdk.getMemoryStats().memoryProfileRateByteCount,
        )
        return PhysicalStormPeakCapturer(acceptanceDir, identity, reads, ::writePrivate)
    }

    /** A peak capture the sampler decided, run on the capture thread; one in flight at a time. */
    private fun submitStormPeakCapture(
        application: MainApplication,
        startElapsedMs: Long,
        decision: PhysicalStormPeakDecision,
        samplePhase: String,
    ) {
        val executor = stormPeakExecutor ?: return
        val policy = stormPeakPolicy ?: return
        if (!stormPeakInFlight.compareAndSet(false, true)) return
        try {
            executor.execute {
                try {
                    val line = stormPeakCapturer(application, startElapsedMs)
                        .capture(decision.label, "peak", samplePhase, decision, policy.thresholdBytes)
                    if ((line["failureCount"] as Int) == 0) stormPeakCompleted.incrementAndGet() else stormPeakFailed.incrementAndGet()
                } catch (error: Exception) {
                    stormPeakFailed.incrementAndGet()
                } finally {
                    stormPeakInFlight.set(false)
                }
            }
        } catch (error: Exception) {
            stormPeakInFlight.set(false)
            stormPeakFailed.incrementAndGet()
        }
    }

    /** The connected-idle baseline, on the capture thread, before the peak captures are armed. */
    private fun captureStormPeakBaseline(application: MainApplication, startElapsedMs: Long): Map<String, Any?> {
        val executor = checkNotNull(stormPeakExecutor) { "storm peak profile is not enabled" }
        val policy = checkNotNull(stormPeakPolicy) { "storm peak profile is not enabled" }
        check(stormPeakInFlight.compareAndSet(false, true)) { "a storm peak capture is in flight" }
        val line = try {
            executor.submit<Map<String, Any?>> {
                stormPeakCapturer(application, startElapsedMs)
                    .capture(STORM_PEAK_BASELINE_LABEL, "baseline", phase, null, policy.thresholdBytes)
            }.get(120, TimeUnit.SECONDS)
        } finally {
            stormPeakInFlight.set(false)
        }
        if ((line["failureCount"] as Int) == 0) stormPeakCompleted.incrementAndGet() else stormPeakFailed.incrementAndGet()
        policy.arm()
        return line
    }

    /** Lets a capture in flight finish, then stops the capture thread. */
    private fun drainStormPeakCaptures() {
        val executor = stormPeakExecutor ?: return
        executor.shutdown()
        check(executor.awaitTermination(120, TimeUnit.SECONDS)) { "storm peak capture did not finish" }
    }

    /** After the consent step the app must hold Android's VPN consent, or the command fails now as vpn-consent-missing. */
    private fun requireVpnConsent() {
        requirePhysicalVpnConsent(
            settleMillis = PHYSICAL_VPN_CONSENT_SETTLE_MILLIS,
            nowMillis = SystemClock::elapsedRealtime,
            sleepMillis = SystemClock::sleep,
        ) { VpnService.prepare(context) != null }
    }

    private fun stopClient(connectVc: ConnectViewController, device: DeviceLocal) {
        if (device.connectEnabled || connectVc.connected) {
            connectVc.disconnect()
            waitFor(PhysicalWaitStage.CLIENT_DISCONNECT, CONNECT_TIMEOUT_MILLIS) {
                !device.connectEnabled && !connectVc.connected
            }
        }
    }

    private fun stopProvider(application: MainApplication, device: DeviceLocal) {
        if (device.provideEnabled || device.provideMode != Sdk.ProvideModeNone) {
            application.deviceManager.provideControlMode = ProvideControlMode.NEVER
            device.providePaused = true
            waitFor(PhysicalWaitStage.PROVIDER_STOP, CONNECT_TIMEOUT_MILLIS) {
                !device.provideEnabled && device.provideMode == Sdk.ProvideModeNone
            }
        }
    }

    private fun configureClientMode(device: DeviceLocal, mode: String) {
        require(mode in setOf(Sdk.TransportModeH1, Sdk.TransportModeH3, Sdk.TransportModeAuto)) {
            "unsupported transport mode"
        }
        device.transportSettings = Sdk.transportSettingsWithMode(
            Sdk.defaultTransportSettings(),
            mode,
        )
        waitFor(PhysicalWaitStage.TRANSPORT_POLICY) { device.transportSettings?.mode == mode }
    }

    private fun connectPublic(
        application: MainApplication,
        device: DeviceLocal,
        connectVc: ConnectViewController,
        mode: String,
    ) {
        require(!privateRelayOnly) { "private relay cannot select a public country pool" }
        require(hostedTransportPolicy.isEmpty() || mode == Sdk.TransportModeH1) { "hosted H1 policy refuses other public modes" }
        stopClient(connectVc, device)
        stopProvider(application, device)
        configureClientMode(device, mode)
        carrierBaseline = carrierBytes(device)
        val locationsVc = device.openLocationsViewController()
        var expectedConnectionGeneration = 0L
        try {
            locationsVc.start()
            var selected: ConnectLocation? = null
            waitFor(PhysicalWaitStage.US_COUNTRY_POOL, CONNECT_TIMEOUT_MILLIS) {
                val countries = locationsVc.filteredLocations?.countries ?: return@waitFor false
                val locations = (0 until countries.len()).mapNotNull { countries.get(it) }
                val index = physicalUsCountryIndex(locations.map {
                    PhysicalCountryCandidate(it.countryCode, it.connectLocationId?.locationId?.idStr,
                        it.locationType == Sdk.LocationTypeCountry, it.connectLocationId?.bestAvailable == true)
                }) ?: return@waitFor false
                selected = locations[index]
                true
            }
            connectVc.connect(checkNotNull(selected))
            expectedConnectionGeneration = checkNotNull(device.windowStatus).connectionGeneration
        } finally {
            locationsVc.stop()
            device.closeLocationsViewController(locationsVc)
        }
        uiDevice.clickVerifiedVpnConsentIfPresent()
        requireVpnConsent()
        runPhysicalPublicEgress(
            expectedConnectionGeneration = expectedConnectionGeneration,
            timeoutMillis = CONNECT_TIMEOUT_MILLIS,
            nowMillis = SystemClock::elapsedRealtime,
            sleepMillis = SystemClock::sleep,
            routeState = {
                // Provider events must belong to the current destination owner.
                val before = device.windowStatus
                val providers = liveProviders(device)
                val after = device.windowStatus
                PhysicalPublicRouteState(
                    controllerConnected = connectVc.connected,
                    connectEnabled = device.connectEnabled,
                    tunnelStarted = device.tunnelStarted,
                    generationBefore = before?.connectionGeneration ?: 0L,
                    generationAfter = after?.connectionGeneration ?: 0L,
                    minSatisfied = before?.minSatisfied == true && after?.minSatisfied == true,
                    failed = before?.failed != false || after?.failed != false,
                    providers = providers,
                    windowBefore = publicWindowSnapshot(before),
                    windowAfter = publicWindowSnapshot(after),
                    vpnRequestStart = application.vpnRequestStart,
                )
            },
            // Byte progress is proved only after independent window admission.
            egressProof = { peerEgressProbeWithTrafficProof(device) },
        )
        waitFor(PhysicalWaitStage.US_PROVIDER_CARRIER_EVIDENCE, CONNECT_TIMEOUT_MILLIS) {
            physicalLiveCountry(liveProviders(device)) == "US" &&
                physicalSelectedCarriers(carrierBaseline, carrierBytes(device), device.connectEnabled).isNotEmpty()
        }
    }

    private fun configurePrivateRelay(device: DeviceLocal, retireProvider: () -> Unit = {}) {
        if (privateRelayOnly) privateRelayConfigured = false
        configurePrivateRelayOnly(privateRelayOnly,
            retireProvider = retireProvider,
            disableDirect = { device.setTransferDiagAllowDirect(true, false) },
            setClientH1 = {
                device.transportSettings = Sdk.transportSettingsWithMode(Sdk.defaultTransportSettings(), Sdk.TransportModeH1)
            },
            setProviderH1 = {
                device.providerTransportSettings = Sdk.transportSettingsWithMode(Sdk.defaultProviderTransportSettings(), Sdk.TransportModeH1)
            },
            verifyH1 = {
                check(device.transportSettings?.mode == Sdk.TransportModeH1)
                check(device.providerTransportSettings?.mode == Sdk.TransportModeH1)
            },
        )
        if (privateRelayOnly) privateRelayConfigured = true
    }

    private fun startProvider(
        application: MainApplication,
        device: DeviceLocal,
        connectVc: ConnectViewController,
    ) {
        stopClient(connectVc, device)
        configurePrivateRelay(device) { stopProvider(application, device) }
        application.deviceManager.provideNetworkMode = ProvideNetworkMode.ALL
        application.deviceManager.provideControlMode = ProvideControlMode.NETWORK
        device.providePaused = false
        uiDevice.clickVerifiedVpnConsentIfPresent()
        requireVpnConsent()
        waitFor(PhysicalWaitStage.SAME_NETWORK_PROVIDER, CONNECT_TIMEOUT_MILLIS) {
            device.provideEnabled &&
                device.provideMode == Sdk.ProvideModeNetwork &&
                device.tunnelStarted
        }
    }

    private fun peerLocation(
        peerVc: PeerViewController,
        networkPeer: Boolean,
        privatePin: String? = null,
    ): ConnectLocation? {
        val expectedPeerId = privatePin ?: expectedPeerFile
            .takeIf(File::isFile)
            ?.readText()
            ?.trim()
            ?.also {
                check(it.matches(Regex("[A-Za-z0-9._-]+"))) {
                    "physical expected peer ID is invalid"
                }
            }
            ?.takeIf(String::isNotEmpty)
        val peers = peerVc.peers ?: return null
        for (i in 0 until peers.len()) {
            val peer = peers.get(i) ?: continue
            if (!peer.provideEnabled || peer.clientId == null) continue
            if (!privateRelayPeerMatches(expectedPeerId, peer.clientId.idStr)) continue
            val locationId = ConnectLocationId()
            locationId.clientId = peer.clientId
            return ConnectLocation().apply {
                connectLocationId = locationId
                name = if (networkPeer) "same-network-peer" else "fixed-platform-peer"
                this.networkPeer = networkPeer
            }
        }
        return null
    }

    private fun connectPeer(
        application: MainApplication,
        device: DeviceLocal,
        connectVc: ConnectViewController,
        peerVc: PeerViewController,
        mode: String,
        networkPeer: Boolean,
    ) {
        stopClient(connectVc, device)
        stopProvider(application, device)
        if (privateRelayOnly) {
            requirePrivateRelayPeerMode(networkPeer, mode)
        }
        val privatePin = if (privateRelayOnly) capturePrivateRelayPin {
            expectedPeerFile.takeIf(File::isFile)?.readText()
        } else null
        configurePrivateRelay(device)
        if (mode.isNotEmpty()) configureClientMode(device, mode)
        carrierBaseline = carrierBytes(device)
        waitFor(PhysicalWaitStage.CONNECTABLE_PEER, PEER_TIMEOUT_MILLIS) {
            peerLocation(peerVc, networkPeer, privatePin) != null
        }
        val selectedPeer = checkNotNull(peerLocation(peerVc, networkPeer, privatePin))
        val expectedPeerId = privatePin ?: checkNotNull(selectedPeer.connectLocationId?.clientId?.idStr)
        check(privateRelayPeerMatches(expectedPeerId, selectedPeer.connectLocationId?.clientId?.idStr))
        val timing = PhysicalPeerConnectTiming(
            SystemClock.elapsedRealtime(), CONNECT_TIMEOUT_MILLIS, commandStartedAtMillis,
        )
        peerTimingEvidence.startConnect(timing)
        runPhysicalPeerEgress(
            expectedPeerId = expectedPeerId,
            timing = timing,
            nowMillis = SystemClock::elapsedRealtime,
            sleepMillis = SystemClock::sleep,
            prepareConnection = {
                connectVc.connect(selectedPeer)
                uiDevice.clickVerifiedVpnConsentIfPresent()
                requireVpnConsent()
            },
            routeState = {
                PhysicalPeerRouteState(
                    controllerConnected = connectVc.connected,
                    connectEnabled = device.connectEnabled,
                    tunnelStarted = device.tunnelStarted,
                    requestedPeerId = device.connectLocation?.connectLocationId?.clientId?.idStr,
                    providers = liveProviders(device),
                )
            },
            egressProof = { peerEgressProbeWithTrafficProof(device) },
        )
        waitFor(PhysicalWaitStage.PEER_CARRIER_EVIDENCE, CONNECT_TIMEOUT_MILLIS) {
            physicalSelectedPeer(device.connectLocation?.connectLocationId?.clientId?.idStr,
                liveProviders(device), device.connectEnabled).isNotEmpty() &&
                physicalSelectedCarriers(carrierBaseline, carrierBytes(device), device.connectEnabled).isNotEmpty()
        }
    }

    private fun commandResult(
        command: String,
        application: MainApplication,
        device: DeviceLocal,
        connectVc: ConnectViewController,
        peerVc: PeerViewController,
        startElapsedMs: Long,
    ): Boolean {
        val parts = command.trim().split('|', limit = 3)
        require(parts.size >= 2) { "invalid physical command" }
        val id = parts[0]
        val verb = parts[1]
        val argument = parts.getOrElse(2) { "" }
        require(id.matches(Regex("[A-Za-z0-9._-]+"))) { "invalid physical command ID" }
        require(argument.matches(Regex("[A-Za-z0-9._-]*"))) { "invalid physical command argument" }
        requireScopedHostedH1Command(hostedTransportPolicy, qualificationScope, verb, argument)
        requirePhysicalConnectStormCommand(connectStorm, verb, argument)
        requirePhysicalStormPeakCommand(stormPeakLaunch != null, verb, argument)
        peerTimingEvidence.beginCommand()
        commandStartedAtMillis = SystemClock.elapsedRealtime()
        if (verb == "peer-connect" || verb == "peer-platform-connect") {
            peerTimingEvidence.beginPeerConnect()
        }
        phase = when (verb) {
            "phase" -> argument.ifEmpty { "idle" }
            else -> "$verb${if (argument.isEmpty()) "" else "-$argument"}"
        }
        status(id, "running", application, startElapsedMs)
        when (verb) {
            "phase" -> Unit
            "connect" -> connectPublic(application, device, connectVc, argument)
            "disconnect" -> stopClient(connectVc, device)
            "provide" -> startProvider(application, device, connectVc)
            "stop-provide" -> stopProvider(application, device)
            "peer-connect" -> connectPeer(
                application,
                device,
                connectVc,
                peerVc,
                argument,
                true,
            )
            "peer-platform-connect" -> connectPeer(
                application,
                device,
                connectVc,
                peerVc,
                argument,
                false,
            )
            "probe" -> {
                // a failed probe is the app's failure: the session holds for finish
                val address = try {
                    peerEgressProbeWithTrafficProof(device)
                } catch (error: InterruptedException) {
                    throw error
                } catch (error: PhysicalCommandFailure) {
                    throw error
                } catch (error: AssertionError) {
                    throw PhysicalEgressProbeFailure(null, error)
                } catch (error: Exception) {
                    throw PhysicalEgressProbeFailure(null, error)
                }
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    JSONObject().put("address", address),
                )
                return false
            }
            "provider-proof" -> waitFor(
                PhysicalWaitStage.PROVIDER_TRAFFIC_COUNTERS,
                EGRESS_TIMEOUT_MILLIS,
            ) {
                val stats = device.providerPacketStats ?: return@waitFor false
                stats.remoteEgressPacketCount > 0 &&
                    stats.remoteEgressByteCount > 0 &&
                    stats.remoteIngressPacketCount > 0 &&
                    stats.remoteIngressByteCount > 0
            }
            "free-memory" -> {
                diagnosticCommandCount.incrementAndGet()
                val before = retainCommandRuntime(startElapsedMs, "free-memory-before")
                Sdk.freeMemory()
                val after = retainCommandRuntime(startElapsedMs, "free-memory-after")
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    JSONObject().put("beforeBytes", before).put("afterBytes", after),
                )
                return false
            }
            "trim-memory" -> {
                diagnosticCommandCount.incrementAndGet()
                val before = retainCommandRuntime(startElapsedMs, "trim-memory-before")
                Sdk.trimMemory()
                val after = retainCommandRuntime(startElapsedMs, "trim-memory-after")
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    JSONObject().put("beforeBytes", before).put("afterBytes", after),
                )
                return false
            }
            "ioloop-clock" -> {
                val diagnostic = checkNotNull(ioLoopDiagnostics) { "native-loop diagnostic not enabled" }
                require(argument.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")))
                val output = File(acceptanceDir, "physical-ioloop-clock-$argument.json")
                check(!output.exists()) { "native-loop clock evidence already exists" }
                val anchor = JSONObject(diagnostic.clockAnchorJson())
                    .put("sessionId", memorySessionId)
                    .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
                    .put("pid", Process.myPid())
                    .put("qualificationEligible", false)
                writePrivate(output, anchor.toString() + "\n")
                diagnosticCommandCount.incrementAndGet()
                status(id, "complete", application, startElapsedMs,
                    JSONObject().put("clockName", output.name).put("clockBytes", output.length()))
                return false
            }
            "owner-census" -> {
                diagnosticCommandCount.incrementAndGet()
                val owners = writeMemoryOwnerDiagnostic(device, acceptanceDir, argument)
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    JSONObject().put("censusName", owners.name).put("censusBytes", owners.length()),
                )
                return false
            }
            "goroutine-stacks" -> {
                require(argument.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))) {
                    "a bounded diagnostic label is required"
                }
                val stacks = File(acceptanceDir, "physical-stacks-$argument.txt")
                check(!stacks.exists()) { "diagnostic evidence already exists" }
                val extra = JSONObject()
                ioLoopDiagnostics?.let { diagnostic ->
                    // Same owned request and clock; no additional diagnostic command.
                    val pacing = diagnostic.pacingSnapshotJson(device)
                    check(pacing.toByteArray(Charsets.UTF_8).size <= 64 * 1024) { "pacing evidence exceeds bound" }
                    extra.put("pacingJson", pacing)
                }
                Sdk.writeGoroutineStacks(stacks.absolutePath)
                check(stacks.isFile && stacks.length() > 0) { "goroutine evidence is empty" }
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    extra.put("stacksName", stacks.name).put("stacksBytes", stacks.length()),
                )
                return false
            }
            "heap-profile" -> {
                diagnosticCommandCount.incrementAndGet()
                require(argument.isNotEmpty()) { "heap profile label is required" }
                val profile = File(acceptanceDir, "physical-heap-$argument.pprof")
                val before = retainCommandRuntime(startElapsedMs, "heap-profile-before")
                Sdk.writeHeapProfile(profile.absolutePath)
                val after = retainCommandRuntime(startElapsedMs, "heap-profile-after")
                status(
                    id,
                    "complete",
                    application,
                    startElapsedMs,
                    JSONObject()
                        .put("profileName", profile.name)
                        .put("profileBytes", profile.length())
                        .put("beforeBytes", before)
                        .put("afterBytes", after),
                )
                return false
            }
            "snapshot" -> Unit
            "storm-sampler" -> if (argument == "start") startStormSampler(application, startElapsedMs) else stopStormSampler()
            STORM_PEAK_CAPTURE_VERB -> {
                diagnosticCommandCount.incrementAndGet()
                val line = captureStormPeakBaseline(application, startElapsedMs)
                status(id, "complete", application, startElapsedMs, JSONObject(physicalJsonText(line)))
                return false
            }
            // The cellular precheck's HTTPS fetches, before the storm's first connect;
            // every failure is in its row, and the command completes.
            PHYSICAL_LINK_HTTPS_VERB -> {
                val targets = physicalLinkHttpsTargets(
                    runCatching { device.networkSpace?.apiUrl }.getOrNull(), BuildConfig.BRINGYOUR_BUNDLE_HOST_NAME,
                )
                val rows = physicalLinkHttpsProbe(targets, PhysicalLinkHttpsSockets, System::nanoTime)
                status(id, "complete", application, startElapsedMs,
                    JSONObject().put("linkHttps", org.json.JSONArray(physicalJsonText(rows))))
                return false
            }
            // Rebuild every window to the installed destination, as a user's reconnect does.
            "storm-reconnect" -> device.reconnect(checkNotNull(device.connectLocation) { "storm reconnect requires a destination" })
            "finish" -> {
                // The storm sampler joins before the memory teardown begins. Only
                // its explicit stop is checked; finish must still reach teardown.
                if (stormSamplerState.running()) runCatching { stopStormSampler() }
                beginMemoryTeardown(device, id)
                stopClient(connectVc, device)
                stopProvider(application, device)
                status(id, "complete", application, startElapsedMs)
                return true
            }
            else -> throw IllegalArgumentException("unsupported physical command")
        }
        status(id, "complete", application, startElapsedMs)
        return false
    }

    @Test(timeout = 10_800_000)
    fun physicalLowbarSession() {
        val arguments = InstrumentationRegistry.getArguments()
        credentialDiagnostics = physicalCredentialDiagnosticsEnabled(arguments.getString(PHYSICAL_CREDENTIAL_DIAGNOSTICS_ARGUMENT))
        val ioLoopDiagnosticOption = arguments.getString("ioLoopDiagnostic")
        val ioLoopDiagnosticRequested = physicalIoLoopDiagnosticRequested(ioLoopDiagnosticOption, BuildConfig.DEBUG)
        credentialCheckpoint(PhysicalCredentialStage.TEST_METHOD_ENTRY)
        val expectedBuildId = arguments.getString("acceptanceBuildId").orEmpty()
        assertTrue("acceptanceBuildId argument is required", expectedBuildId.isNotBlank())
        assertEquals(
            "installed app is not the APK built for this physical run",
            expectedBuildId,
            BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID,
        )
        assertEquals("main", BuildConfig.BRINGYOUR_BUNDLE_ENV_NAME)
        assertEquals("bringyour.com", BuildConfig.BRINGYOUR_BUNDLE_HOST_NAME)

        acceptanceDir.mkdirs()
        commandFile.delete()
        statusFile.delete()
        samplesFile.delete()
        statusRuntimeFile.delete()
        teardownMemoryFile.delete()
        teardownFallbackFile.delete()
        diagnosticsFile.delete()
        summaryFile.delete()
        startupGoroutinesFile.delete()
        clearPhysicalStormPeakFiles(acceptanceDir)

        val application = context.applicationContext as MainApplication
        val ledgerFailure = AtomicReference<Throwable?>()
        val removeAllocationListener = application.addLoginClientAllocationListener { allocation ->
            runCatching { activeClientLedger.retain(allocation.clientId) }
                .onFailure {
                    ledgerFailure.compareAndSet(null, CleanupLedgerFailureException(it))
                }
        }
        val stopped = AtomicBoolean(false)
        val summary = SampleSummary()
        val startElapsedMs = SystemClock.elapsedRealtime()
        val startUnixMs = System.currentTimeMillis()
        var sessionFailure: Throwable? = null
        val previousDiagnosticOptIn = Sdk.setTransferDiagnosticSnapshotsEnabled(true)
        try {
            if (ioLoopDiagnosticRequested) {
                instrumentation.runOnMainSync {
                    check(application.ioLoopDiagnostics == null) { "native-loop diagnostic already owned" }
                    check(application.service?.get()?.hasPacketFlowForDiagnostic() != true) { "native loop predates diagnostic" }
                    val diagnostic = Sdk.newIoLoopDiagnosticSession()
                    ioLoopDiagnostics = diagnostic
                    application.ioLoopDiagnostics = diagnostic
                }
            }
            withPhysicalCredentialCheckpoints(
                checkpoint = ::credentialCheckpoint,
                launchLoggedOut = { launchLoggedOutApp(application) },
                login = { loginWithPassword(application, ledgerFailure) },
            )
            sessionFailure = runOwnedDeviceSession(application, startElapsedMs, startUnixMs, stopped, summary, ledgerFailure)
        } catch (error: Throwable) {
            sessionFailure = error
            runCatching { failureStatus(activeCommandId, application, startElapsedMs, captureFailure(error)) }
                .onFailure(error::addSuppressed)
            throw error
        } finally {
            // A separate helper scope releases the original device/Java bridge
            // holders before the outer owner requests the terminal native read.
            if (!memoryTeardown.ownerScopeEntered) {
                closeOwnedDeviceScope(application, application.device, null, null, null, stopped, startUnixMs, summary)
            }
            runCatching { Sdk.setTransferDiagnosticSnapshotsEnabled(previousDiagnosticOptIn) }
                .onFailure { memoryTeardown.failures.add("restore-diagnostics") }
            runCatching { removeAllocationListener() }
                .onFailure { memoryTeardown.failures.add("remove-allocation-listener") }
            memoryTeardown.referencesReleased = true
            memoryTeardown.referencesReleasedTimeUnixMs = System.currentTimeMillis()
            val finalError = runCatching { finishMemoryTeardown(summary) }.exceptionOrNull()
            if (finalError != null) {
                if (sessionFailure != null) sessionFailure.addSuppressed(finalError) else throw finalError
            }
        }
        // A failed command remains a failed JUnit result after the exact finish
        // and normal teardown; do not replace the final finish acknowledgment.
        sessionFailure?.let { throw it }
    }

    /** Only this scope retains device/controller wrappers during live commands. */
    private fun runOwnedDeviceSession(
        application: MainApplication,
        startElapsedMs: Long,
        startUnixMs: Long,
        stopped: AtomicBoolean,
        summary: SampleSummary,
        ledgerFailure: AtomicReference<Throwable?>,
    ): PhysicalCommandFailure? {
        memoryTeardown.ownerScopeEntered = true
        var device: DeviceLocal? = null
        var connectVc: ConnectViewController? = null
        var peerVc: PeerViewController? = null
        var sampler: Thread? = null
        try {
            val activeDevice = checkNotNull(application.device)
            device = activeDevice
            connectVc = activeDevice.openConnectViewController().also { it.start() }
            peerVc = activeDevice.openPeerViewController().also { it.start() }
            sampler = startSampler(application, startElapsedMs, startUnixMs, stopped, summary)
            phase = "ready"
            status("0", "ready", application, startElapsedMs)
            var lastCommandId = ""
            val commandOwner = PhysicalCommandOwner()
            val deadline = startElapsedMs + MAX_SESSION_MILLIS
            var finished = false
            while (!finished && SystemClock.elapsedRealtime() < deadline) {
                val text = runCatching { commandFile.readText().trim() }.getOrDefault("")
                if (text.isNotEmpty()) activeCommandId = text.substringBefore('|')
                ledgerFailure.get()?.let { throw it }
                (application.loginStartupState.value as? LoginStartupState.Failed)?.let {
                    throw LoginStartupFailureException(it)
                }
                if (text.isNotEmpty()) {
                    val id = text.substringBefore('|')
                    if (id != lastCommandId) {
                        lastCommandId = id
                        activeCommandId = id
                        finished = commandOwner.run(
                            finish = text.split('|', limit = 3).getOrNull(1) == "finish",
                            command = {
                                commandResult(text, application, activeDevice,
                                    checkNotNull(connectVc), checkNotNull(peerVc), startElapsedMs)
                            },
                            failed = { error ->
                                failureStatus(id, application, startElapsedMs, captureFailure(error), cleanupOnly = true)
                            },
                        )
                    }
                }
                SystemClock.sleep(COMMAND_POLL_MILLIS)
            }
            assertTrue("physical session reached its safety timeout", finished)
            return commandOwner.failure
        } catch (error: Throwable) {
            runCatching { captureFailure(error) }.onFailure(error::addSuppressed)
            throw error
        } finally {
            closeOwnedDeviceScope(application, device, connectVc, peerVc, sampler, stopped, startUnixMs, summary)
            device = null
            connectVc = null
            peerVc = null
            sampler = null
        }
    }

    /** Native channel ownership is independent of every holder in this scope. */
    private class MemoryTeardownState {
        var observer: MemoryTeardownObservation? = null
        var ownerScopeEntered = false
        var finishCommandId = ""
        var beginTimeUnixMs = 0L
        var deviceDrainerJoined = false
        var deviceRingDrained = false
        var deviceJoined = false
        var postJoinOwnership: JSONObject? = null
        val postJoinOwnershipReadAttempted = AtomicBoolean(false)
        var referencesReleased = false
        var referencesReleasedTimeUnixMs = 0L
        val failures = mutableListOf<String>()
    }

    private fun beginMemoryTeardown(device: DeviceLocal, commandId: String) {
        if (memoryTeardown.observer != null) return
        memoryTeardown.finishCommandId = commandId
        memoryTeardown.beginTimeUnixMs = System.currentTimeMillis()
        memoryTeardown.observer = device.beginMemoryTeardownObservation()
    }

    /** This join is on the instrumentation thread, never inside a UI callback. */
    private fun closeOwnedDeviceScope(
        application: MainApplication,
        device: DeviceLocal?,
        connectVc: ConnectViewController?,
        peerVc: PeerViewController?,
        sampler: Thread?,
        stopped: AtomicBoolean,
        startUnixMs: Long,
        summary: SampleSummary,
    ) {
        fun attempt(stage: String, action: () -> Unit) {
            runCatching(action).onFailure { memoryTeardown.failures.add(stage) }
        }
        // no peak capture reads the device while its owner closes
        stormPeakExecutor?.let { executor ->
            if (!executor.isTerminated) attempt("storm-peak-capture-stop") {
                executor.shutdownNow()
                check(executor.awaitTermination(60, TimeUnit.SECONDS))
            }
        }
        if (device != null) {
            attempt("observer-begin") { beginMemoryTeardown(device, activeCommandId) }
            attempt("stop-client") { connectVc?.let { stopClient(it, device) } }
            attempt("stop-provider") { stopProvider(application, device) }
            attempt("close-peer-controller") { peerVc?.stop(); peerVc?.let(device::closePeerViewController) }
            attempt("close-connect-controller") { connectVc?.stop(); connectVc?.let(device::closeConnectViewController) }
        }
        var nativeLoopJoinDeadlineElapsedMs: Long? = null
        closePhysicalMemoryOwner(
            stop = { stopped.set(true) },
            joinDrainer = {
                requirePhysicalMemoryDrainerJoined(sampler, exporterFailed)
                memoryTeardown.deviceDrainerJoined = true
            },
            // Only this request runs on the UI thread. Both waits stay here.
            logout = { instrumentation.runOnMainSync { application.logout() } },
            joinDevice = {
                if (ioLoopDiagnostics != null) nativeLoopJoinDeadlineElapsedMs = SystemClock.elapsedRealtime() + 120_000L
                observePhysicalJoinedMemoryOwnership(
                    attempted = memoryTeardown.postJoinOwnershipReadAttempted,
                    waitForDeviceClose = { memoryTeardown.observer?.waitForDeviceClose(120_000) == true },
                    readOwnership = { joinedAt ->
                        memoryTeardown.deviceJoined = true
                        capturePostJoinOwnership(checkNotNull(device), joinedAt)
                    },
                )
            },
            drainDeviceRing = {
                val joinedDevice = checkNotNull(device)
                FileOutputStream(samplesFile, true).bufferedWriter().use { writer ->
                    for (record in takePrimitiveSamples(joinedDevice, startUnixMs)) {
                        summary.observe(record)
                        writer.append(record.toString()).append('\n')
                    }
                    writer.flush()
                }
                memoryTeardown.deviceRingDrained = true
            },
            failed = { stage -> memoryTeardown.failures.add(stage) },
        )
        ioLoopDiagnostics?.let { diagnostic ->
            finishPhysicalIoLoopDiagnostic(
                mainFence = {
                    instrumentation.runOnMainSync {
                        check(application.ioLoopDiagnostics === diagnostic)
                        check(application.device == null)
                        application.service?.get()?.requireNoIoLoopForDiagnostic()
                    }
                },
                snapshot = {
                    val remainingJoinMillis = (nativeLoopJoinDeadlineElapsedMs?.minus(SystemClock.elapsedRealtime()) ?: 0L)
                        .coerceIn(0L, 120_000L)
                    diagnostic.sealAndSnapshotJson(remainingJoinMillis)
                },
                write = { raw, constructionStopped ->
                    val record = JSONObject(raw)
                        .put("sessionId", memorySessionId)
                        .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
                        .put("pid", Process.myPid())
                        .put("deviceJoined", memoryTeardown.deviceJoined)
                        .put("constructionStopped", constructionStopped)
                    record.put("complete", record.getBoolean("complete") &&
                        memoryTeardown.deviceJoined && constructionStopped)
                    val output = File(acceptanceDir, "physical-ioloop-$memorySessionId.json")
                    check(!output.exists()) { "native-loop receipt already exists" }
                    writePrivate(output, record.toString() + "\n")
                    ioLoopDiagnosticReceiptName = output.name
                    check(record.getBoolean("complete")) { "native-loop diagnostic incomplete" }
                },
                release = {
                    instrumentation.runOnMainSync {
                        if (application.ioLoopDiagnostics === diagnostic) application.ioLoopDiagnostics = null
                    }
                },
                failed = { stage -> memoryTeardown.failures.add(stage) },
            )
            ioLoopDiagnostics = null
        }
    }

    /** Copy one getter read after the actual join, not the old primitive ring.
     * No DeviceLocalMemoryUsage wrapper or other SDK graph escapes this call.
     */
    private fun capturePostJoinOwnership(device: DeviceLocal, joinedAt: Long) {
        check(memoryTeardown.postJoinOwnership == null) { "physical-post-join-ownership-already-read" }
        val readStartedAt = System.currentTimeMillis()
        val usage = device.memoryUsed()
        val snapshot = JSONObject()
            .put("type", "device-memory-ownership-after-join").put("schemaVersion", 1)
            .put("source", "DeviceLocal.MemoryUsed").put("stage", "after-device-join-before-reference-release")
            .put("sessionId", memorySessionId).put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
            .put("pid", Process.myPid()).put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
            .put("observerId", checkNotNull(memoryTeardown.observer).observerId)
            .put("finishCommandId", memoryTeardown.finishCommandId)
            .put("deviceTargetBytes", usage.targetByteCount)
            .put("deviceJoinReturnedTimeUnixMs", joinedAt).put("readStartTimeUnixMs", readStartedAt)
            .put("rootCapacityBytes", usage.transferRootBudgetByteCount)
            .put("rootUsedBytes", usage.transferRootUsedByteCount)
            .put("rootReservedBytes", usage.transferRootReservedByteCount)
            .put("rootReleasedBytes", usage.transferRootReleasedByteCount)
            .put("receiveAndPackUsedBytes", usage.clientReceiveByteCount)
            .put("packUsedBytes", usage.packQueueUsedByteCount)
            .put("clientTransferUsedBytes", usage.clientTransferUsedByteCount)
            .put("providerTransferUsedBytes", usage.providerTransferUsedByteCount)
            .put("natUsedBytes", usage.natUsedByteCount)
            .put("natReservedBytes", usage.natReservedByteCount)
            .put("natReleasedBytes", usage.natReleasedByteCount)
            .put("peerPinUsedBytes", usage.peerKeyPinUsedByteCount)
            .put("peerPinReservedBytes", usage.peerKeyPinReservedByteCount)
            .put("peerPinReleasedBytes", usage.peerKeyPinReleasedByteCount)
            .put("platformUsedBytes", usage.platformTransportUsedByteCount)
            .put("platformUsedCount", usage.platformTransportUsedCount)
            .put("platformPendingH1Count", usage.platformTransportPendingH1Count)
            .put("platformPendingH1Bytes", usage.platformTransportPendingH1Bytes)
            .put("platformPendingHandoffCount", usage.platformTransportPendingHandoffCount)
            .put("platformActiveHandoffCount", usage.platformTransportActiveHandoffCount)
            .put("platformReservedBytes", usage.platformTransportReservedBytes)
            .put("platformReleasedBytes", usage.platformTransportReleasedBytes)
            .put("readEndTimeUnixMs", System.currentTimeMillis())
        memoryTeardown.postJoinOwnership = snapshot
    }

    private fun takePrimitiveSamples(device: DeviceLocal, startUnixMs: Long): List<JSONObject> {
        val batch = JSONObject(device.takeMemorySamplesJson())
        val schemaValue = physicalMemoryLong(batch.opt("schema"))
        val dropped = physicalMemoryLong(batch.opt("dropped"))
        check(schemaValue == 13L && dropped >= 0) { "physical-memory-batch-invalid" }
        val schema = schemaValue.toInt()
        val samples = batch.getJSONArray("samples")
        check(samples.length() > 0 || dropped == 0L) { "physical-memory-empty-dropped-batch" }
        return buildList {
            for (i in 0 until samples.length()) {
                add(primitiveSample(samples.getJSONObject(i), startUnixMs, schema, if (i == 0) dropped else 0))
            }
        }
    }

    /** Retains an existing GetMemoryStats read; this makes no new Go read. */
    private fun retainStatusRuntime(runtimeBytes: Long, limitBytes: Long, rateBytes: Long, timeUnixMs: Long, elapsedMs: Long,
        readKind: String = "status", memStatsRuntimeBytes: Long, trimCount: Long, trimBefore: Long, trimAfter: Long): Long {
        val sequence = statusRuntimeReadCount.incrementAndGet()
        statusRuntimePeak.updateAndGet { current -> maxOf(current, runtimeBytes) }
        if (runtimeBytes > GO_RUNTIME_SPIKE_BYTES) statusRuntimeBreaches.incrementAndGet()
        statusAuxiliaryRuntimePeak.updateAndGet { current -> maxOf(current, memStatsRuntimeBytes, trimBefore, trimAfter) }
        for (bytes in listOf(memStatsRuntimeBytes, trimBefore, trimAfter)) {
            if (bytes > GO_RUNTIME_SPIKE_BYTES) statusAuxiliaryRuntimeBreaches.incrementAndGet()
        }
        for (bytes in listOf(trimBefore, trimAfter)) {
            if (trimCount > 0 || bytes > 0) statusMaintenanceValueCount.incrementAndGet()
        }
        val record = JSONObject()
            .put("type", "status-runtime").put("sequence", sequence).put("readKind", readKind)
            .put("timeUnixMs", timeUnixMs).put("elapsedMs", elapsedMs).put("phase", phase)
            .put("pid", Process.myPid()).put("sessionId", memorySessionId)
            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID)
            .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
            .put("goRuntimeBytes", runtimeBytes).put("goMemoryLimitBytes", limitBytes)
            .put("goMemoryProfileRateBytes", rateBytes)
            .put("goMemStatsRuntimeBytes", memStatsRuntimeBytes).put("idleMemoryTrimCount", trimCount)
            .put("lastIdleMemoryTrimBeforeBytes", trimBefore).put("lastIdleMemoryTrimAfterBytes", trimAfter)
        try {
            FileOutputStream(statusRuntimeFile, true).bufferedWriter().use { writer ->
                writer.append(record.toString()).append('\n')
                writer.flush()
            }
        } catch (error: Throwable) {
            exporterFailed.set(true)
            throw error
        }
        return sequence
    }

    /** Keeps the existing diagnostic before/after reads in the same denominator. */
    private fun retainCommandRuntime(startElapsedMs: Long, readKind: String): Long {
        val stats = Sdk.getMemoryStats()
        retainStatusRuntime(stats.totalRuntimeByteCount, stats.memoryLimitByteCount, stats.memoryProfileRateByteCount,
            System.currentTimeMillis(), SystemClock.elapsedRealtime() - startElapsedMs, readKind,
            stats.systemByteCount - stats.heapReleasedByteCount, stats.idleMemoryTrimCount,
            stats.lastIdleMemoryTrimBeforeByteCount, stats.lastIdleMemoryTrimAfterByteCount)
        return stats.totalRuntimeByteCount
    }

    /** Force a fresh native terminal only after the device holder scope exits. */
    private fun finishMemoryTeardown(summary: SampleSummary) {
        val observer = memoryTeardown.observer
        val native = if (observer == null) JSONObject().put("state", "failed") else JSONObject(
            if (memoryTeardown.failures.isEmpty() && !exporterFailed.get() && memoryTeardown.deviceJoined &&
                memoryTeardown.deviceDrainerJoined && memoryTeardown.deviceRingDrained) {
                observer.finishAndTakeJson(5_000)
            } else observer.abortAndTakeJson(5_000),
        )
        val samples = native.optJSONArray("samples")
        var teardownPeak = 0L
        var teardownBreaches = 0L
        for (i in 0 until (samples?.length() ?: 0)) {
            val value = physicalMemoryLong(checkNotNull(samples).getJSONObject(i).opt("goRuntimeBytes"))
            teardownPeak = maxOf(teardownPeak, value)
            if (value > GO_RUNTIME_SPIKE_BYTES) teardownBreaches++
        }
        val count = samples?.length() ?: 0
        val summaryJson = summary.json()
            .put("type", "physical-memory-producer-summary").put("schemaVersion", 1)
            .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID).put("sessionId", memorySessionId).put("pid", Process.myPid())
            .put("observerId", observer?.observerId.orEmpty()).put("finishCommandId", memoryTeardown.finishCommandId)
            .put("exporterFailed", exporterFailed.get()).put("failureCount", memoryTeardown.failures.size)
            .put("devicePrimitiveCount", summary.count.get())
            .put("statusRuntimeReadCount", statusRuntimeReadCount.get())
            .put("teardownPrimitiveCount", count)
            .put("ioLoopDiagnosticReceiptName", ioLoopDiagnosticReceiptName)
            .put("diagnosticRuntimeReadCount", diagnosticBatchesFlushed.get())
            .put("combinedRetainedRuntimeEventCount", summary.count.get() + statusRuntimeReadCount.get() + count + diagnosticBatchesFlushed.get())
            .put("peakGoRuntimeBytes", maxOf(summary.peakGoRuntimeBytes.get(), statusRuntimePeak.get(), teardownPeak,
                diagnosticRuntimePeak.get(), summary.auxiliaryRuntimePeak.get(), statusAuxiliaryRuntimePeak.get()))
            .put("goRuntimeThresholdBreachCount", summary.thresholdBreaches.get() + statusRuntimeBreaches.get() + teardownBreaches + diagnosticRuntimeBreaches.get())
            .put("statusMemStatsSnapshotCount", statusRuntimeReadCount.get())
            .put("auxiliaryMaintenanceValueCount", summary.maintenanceValueCount.get() + statusMaintenanceValueCount.get())
            .put("auxiliaryRuntimeBreachValueCount", summary.auxiliaryRuntimeBreaches.get() + statusAuxiliaryRuntimeBreaches.get())
            .put("auxiliaryValuesAreIndependentSamples", false)
            .put("sampleScope", "retained-runtime-events-not-all-internal-reads-or-continuous-peak")
        fun receipt(summaryFlushed: Boolean): JSONObject = JSONObject().put("type", "physical-memory-teardown").put("schemaVersion", 1)
            .put("memoryProfile", MainApplication.MEMORY_PROFILE_NAME)
            .put("buildId", BuildConfig.URNETWORK_ACCEPTANCE_BUILD_ID).put("sessionId", memorySessionId).put("pid", Process.myPid())
            .put("observerId", observer?.observerId.orEmpty()).put("finishCommandId", memoryTeardown.finishCommandId)
            .put("deviceDrainerJoined", memoryTeardown.deviceDrainerJoined).put("deviceRingDrained", memoryTeardown.deviceRingDrained)
            .put("deviceJoined", memoryTeardown.deviceJoined).put("referencesReleased", memoryTeardown.referencesReleased)
            .put("referencesReleasedTimeUnixMs", memoryTeardown.referencesReleasedTimeUnixMs)
            .put("statusRuntimeReadCount", statusRuntimeReadCount.get()).put("failureCount", memoryTeardown.failures.size)
            .put("devicePrimitiveCount", summary.count.get()).put("diagnosticBatchesProduced", diagnosticBatchesProduced.get())
            .put("diagnosticBatchesFlushed", diagnosticBatchesFlushed.get()).put("diagnosticCommandCount", diagnosticCommandCount.get())
            .put("exporterFailed", exporterFailed.get()).put("filesFlushed", summaryFlushed && !exporterFailed.get())
            .put("producerSummary", summaryJson).put("native", native)
            .put("postJoinOwnership", memoryTeardown.postJoinOwnership ?: JSONObject.NULL)
            .apply { ioLoopDiagnosticReceiptName?.let { put("ioLoopDiagnosticReceiptName", it) } }
        writePhysicalMemoryEvidence(
            summary = { writePrivate(summaryFile, summaryJson.toString() + "\n") },
            native = { summaryFlushed -> writePrivate(teardownMemoryFile, receipt(summaryFlushed).toString() + "\n") },
            fallback = { writePrivate(teardownFallbackFile, receipt(false).toString() + "\n") },
            failed = { stage -> memoryTeardown.failures.add(stage) },
        )
        memoryTeardown.observer = null
        check(memoryTeardown.failures.isEmpty() && !exporterFailed.get() && native.optString("state") == "complete") {
            "physical-memory-teardown-incomplete"
        }
    }

    private companion object {
        const val UI_TIMEOUT_MILLIS = 30_000L
        const val AUTH_TIMEOUT_MILLIS = 90_000L
        const val CONNECT_TIMEOUT_MILLIS = 120_000L
        const val PEER_TIMEOUT_MILLIS = 180_000L
        const val EGRESS_TIMEOUT_MILLIS = 45_000L
        const val COMMAND_POLL_MILLIS = 250L
        const val SAMPLE_INTERVAL_MILLIS = 5_000L
        const val MAX_SESSION_MILLIS = 10_200_000L
        val GO_RUNTIME_SPIKE_BYTES = physicalMemoryRuntimeThresholdBytes(MainApplication.MEMORY_PROFILE_NAME)
    }
}
