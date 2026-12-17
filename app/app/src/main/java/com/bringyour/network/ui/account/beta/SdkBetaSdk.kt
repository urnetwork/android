package com.bringyour.network.ui.account.beta

import com.bringyour.network.DeviceManager
import com.bringyour.network.analytics.ClientEvents
import com.bringyour.sdk.EarlyAccessArgs
import com.bringyour.sdk.EarlyAccessCallback
import com.bringyour.sdk.EarlyAccessResult
import com.bringyour.sdk.GetSidecarAvailabilityCallback
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SubscriptionBalanceResult
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The beta's calls over the sdk (beta-sdk-early-access): the signed-in
 * network from the jwt, the sidecar availability read, the request and leave
 * calls on the program `sidecar`, and the four events from the sdk's
 * constructors, surface build. No JVM test loads this file: the rules are
 * BetaAccess's and BetaMembership's, over a fake.
 */
@Singleton
class SdkBetaSdk @Inject constructor(
    private val deviceManager: DeviceManager,
) : BetaSdk {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun followNetwork(onChange: (String?) -> Unit) {
        scope.launch {
            deviceManager.jwtFlow
                .map { jwt -> jwt?.networkId?.idStr }
                .distinctUntilChanged()
                .collect { onChange(it) }
        }
    }

    override fun readAvailability(answer: (Boolean?) -> Unit) {
        val api = deviceManager.device?.api
        if (api == null) {
            answer(null)
            return
        }
        api.getSidecarAvailability(GetSidecarAvailabilityCallback { result, err ->
            // a failed read is no answer: Burner and Bot stay off
            answer(if (err != null || result == null) null else result.available)
        })
    }

    override fun request(answer: (BetaCallResult) -> Unit) {
        val api = deviceManager.device?.api
        if (api == null) {
            answer(BetaCallResult.FAILED)
            return
        }
        api.earlyAccessRequest(programArgs(), EarlyAccessCallback { result, err -> answer(callResult(result, err)) })
    }

    override fun leave(answer: (BetaCallResult) -> Unit) {
        val api = deviceManager.device?.api
        if (api == null) {
            answer(BetaCallResult.FAILED)
            return
        }
        api.earlyAccessLeave(programArgs(), EarlyAccessCallback { result, err -> answer(callResult(result, err)) })
    }

    override fun send(event: BetaEvent) {
        val program = Sdk.EarlyAccessProgramSidecar
        ClientEvents.send(
            when (event) {
                BetaEvent.CardShown -> Sdk.newEarlyAccessCardShownEvent(program, Sdk.EarlyAccessSurfaceBuild)
                BetaEvent.Requested -> Sdk.newEarlyAccessRequestedEvent(program, Sdk.EarlyAccessSurfaceBuild)
                is BetaEvent.Left -> Sdk.newEarlyAccessLeftEvent(
                    program,
                    if (event.fromBeta) Sdk.EarlyAccessLeftFromBeta else Sdk.EarlyAccessLeftFromWaitlist,
                )
                // the sdk's constructor makes nothing outside its closed set
                is BetaEvent.LinkTapped -> Sdk.newEarlyAccessLinkTappedEvent(program, event.platform)
            }
        )
    }

    private fun programArgs(): EarlyAccessArgs = EarlyAccessArgs().apply {
        program = Sdk.EarlyAccessProgramSidecar
    }

    companion object {
        private fun callResult(result: EarlyAccessResult?, err: Exception?): BetaCallResult = when {
            err != null || result == null -> BetaCallResult.FAILED
            result.isGuestRefusal() -> BetaCallResult.GUEST
            result.error != null -> BetaCallResult.REFUSED
            else -> BetaCallResult.TAKEN
        }

        /**
         * A plan read's `early_access.sidecar` through the sdk's beta snapshot
         * (Sdk.newEarlyAccessSnapshot), which already narrows what the server
         * sent; HIDDEN before the first read.
         */
        fun earlyAccessFromPlan(result: SubscriptionBalanceResult?, guest: Boolean): EarlyAccessState {
            val snapshot = Sdk.newEarlyAccessSnapshot(Sdk.EarlyAccessProgramSidecar, result, guest)
                ?: return EarlyAccessState.HIDDEN
            val view = when (snapshot.view) {
                Sdk.EarlyAccessViewGuest -> EarlyAccessView.GUEST
                Sdk.EarlyAccessViewRequest -> EarlyAccessView.REQUEST
                Sdk.EarlyAccessViewWaiting -> EarlyAccessView.WAITING
                Sdk.EarlyAccessViewPaused -> EarlyAccessView.PAUSED
                Sdk.EarlyAccessViewAdmitted -> EarlyAccessView.ADMITTED
                // hidden, or a view this build does not know: nothing shows
                else -> EarlyAccessView.HIDDEN
            }
            return EarlyAccessState(
                view = view,
                requestTimeMillis = snapshot.requestTimeUnixMillis(),
                place = if (snapshot.hasPlace()) BetaPlace.of(snapshot.position, snapshot.waiting) else null,
                paused = snapshot.paused,
                pauseReason = BetaPauseReason.fromKey(snapshot.pauseReason),
                testflightUrl = snapshot.testflightUrl,
                playUrl = snapshot.playUrl,
                desktopUrl = snapshot.desktopUrl,
                dailyAdmit = snapshot.dailyAdmit,
            )
        }
    }
}

/** Binds the beta's sdk calls. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BetaModule {
    @Binds
    abstract fun bindBetaSdk(sdk: SdkBetaSdk): BetaSdk
}
