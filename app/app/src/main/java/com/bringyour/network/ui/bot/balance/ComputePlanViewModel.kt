package com.bringyour.network.ui.bot.balance

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.BuildConfig
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.settings.disclosures.NativePersonalDisclosures
import com.bringyour.network.ui.upgrade.buyDataLinkAllowed
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarCompute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString

/** The signed-in shell owns the sheets. The intro graph never instantiates this controller. */
@HiltViewModel
internal class ComputePlanViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val gate: SidecarAppGate,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel(), ComputePlanActions {
    internal var ui by mutableStateOf(ComputePlanUi())
        private set
    @Volatile internal var store: ComputePlanStore? = null
    private val distribution = BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION
    private var serial = 0L
    internal var session by mutableStateOf(0L)
        private set
    @Volatile private var visible = false
    private var suggestionKey: String? = null
    internal var suggestion by mutableStateOf<ComputeSuggestion?>(null)
        private set
    private var pending: Pair<Long, String>? = null

    init {
        viewModelScope.launch {
            combine(host.state, gate.open, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _, _ -> Unit }
                .collect {
                    reset()
                    if (visible) loadSuggestion()
                }
        }
        viewModelScope.launch {
            host.events.collect { event ->
                val sidecar = access.sidecar.value ?: return@collect
                val enrollment = access.memberEnrollment(sidecar) ?: return@collect
                if (!visible || !enrollment.observationCurrent) return@collect
                val action = computeEventAction(event.kind, event.fields[SidecarHostEvent.FIELD_OUTCOME], event.generation, enrollment.generation) ?: return@collect
                if (!ui.acceptsEvent(action)) return@collect
                if (ui.busy) {
                    if (pending?.second != "storage") pending = event.generation to action
                } else openEvent(action)
            }
        }
    }

    internal fun showShell(show: Boolean) {
        visible = show
        if (show) {
            session++
            loadSuggestion()
        } else {
            reset()
        }
    }

    // Store one ordinal in device-private preferences, keyed by a digest.
    // No account address, device id, work or prices are written.
    private fun loadSuggestion() {
        val sidecar = access.sidecar.value ?: return
        val sequence = session
        viewModelScope.launch {
            val enrollment = withContext(Dispatchers.IO) {
                access.memberEnrollment(sidecar)?.takeIf { it.verifiedForRead() }
            } ?: return@launch
            val pair = withContext(Dispatchers.IO) {
                val digest = java.security.MessageDigest.getInstance("SHA-256").digest(enrollment.expectedMemberId.toByteArray())
                val key = java.util.Base64.getUrlEncoder().encodeToString(digest)
                val preferences = app.getSharedPreferences("first_suggestions", Context.MODE_PRIVATE)
                key to ComputeSuggestion.entries.getOrNull(preferences.getInt(key, 0))
            }
            if (sequence == session && visible && enrollment.observationCurrent && access.sidecar.value === sidecar) {
                suggestionKey = pair.first
                suggestion = pair.second
            }
        }
    }

    internal fun advance(stage: ComputeSuggestion, used: Boolean) {
        val key = suggestionKey ?: return
        if (stage != suggestion || !visible) return
        val next = stage.after(used)
        suggestion = next
        app.getSharedPreferences("first_suggestions", Context.MODE_PRIVATE).edit().putInt(key, next.ordinal).apply()
    }

    private fun reset() {
        suggestionKey = null
        suggestion = null
        session++
        serial++
        ui = ComputePlanUi()
        pending = null
    }

    private fun openEvent(action: String) {
        val bytes = action.toLongOrNull()
        if (bytes == null) {
            open(action)
        } else {
            run { compute, _ ->
                val estimate = SidecarJson.decodeFromString<ComputeStorageEstimate>(compute.storageEstimate(bytes))
                copy(estimate = estimate, estimatedBytes = bytes, prompt = ComputePrompt("storage"))
            }
        }
    }

    /** Sign-in, handle identity and enrollment are checked around every native read and before each act. */
    private fun run(operation: ComputePlanUi.(SidecarCompute, () -> Unit) -> ComputePlanUi) {
        withDevice { sidecar, verify -> operation(this, sidecar.compute(), verify) }
    }

    private fun withDevice(operation: suspend ComputePlanUi.(Sidecar, () -> Unit) -> ComputePlanUi) {
        if (ui.busy || !visible) return
        val sidecar = access.sidecar.value ?: return
        val binding = access.teamSignIn(sidecar) ?: return
        val enrollment = access.memberEnrollment(sidecar) ?: return
        fun current() = visible && gate.open.value && access.sidecar.value === sidecar && binding.current &&
            enrollment.observationCurrent && sidecarSurfaceRuns(host.state.value)

        if (!current()) return
        val before = ui.copy(failed = false, receipt = null)
        ui = before.copy(busy = true)
        val request = ++serial
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val verify = {
                        check(current() && enrollment.verifiedForRead() && current())
                    }
                    verify()
                    val next = operation(before, sidecar, verify)
                    verify()
                    next
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                before.copy(failed = true, catalog = before.catalog?.copy(requests = null))
            }
            if (serial != request) return@launch
            if (!current()) {
                reset()
                return@launch
            }
            ui = result
            val queued = pending
            pending = null
            if (queued != null && queued.first == enrollment.generation && ui.acceptsEvent(queued.second)) openEvent(queued.second)
        }
    }

    override fun refresh() {
        run { compute, verify ->
            val plans = ComputePlans.decode(compute.tiers())
            verify()
            val balance = compute.balance()
            check(ComputeJson.refusal(balance) == null)
            copy(catalog = plans, reservations = SidecarJson.decodeFromString<ComputeReservations>(balance))
        }
    }

    /** Requests use the current signed-in role. A raised permission or another
     * recipient's copy of a hint cannot supply a request. */
    internal fun readRequests() {
        if (ui.prompt != null) return
        run { compute, _ -> copy(catalog = ComputePlans.decode(compute.tiers())) }
    }

    internal fun reviewRequest(row: ComputeRequestRow) {
        if (ui.prompt != null) return
        run { compute, _ ->
            val fresh = ComputePlans.decode(compute.tiers())
            val sheet = fresh.review(row, distribution)
            copy(catalog = fresh, action = row.action, prompt = sheet)
        }
    }

    override fun open(action: String, sheet: String) {
        withDevice { device, verify ->
            val compute = device.compute()
            val catalog = ComputePlans.decode(compute.tiers())
            val direct = buyDataLinkAllowed(distribution)
            val prompt = when (sheet) {
                "credits" -> {
                    require(catalog.amounts(distribution, "card").isNotEmpty())
                    ComputePrompt(sheet)
                }
                "tiers" -> if (catalog.mayBuy) ComputePrompt(sheet, "mini") else ComputePrompt("request", "mini")
                "enclave", "task" -> ComputePrompt(sheet)
                else -> {
                    val reason = ComputeReason(action, canBuy = catalog.direct(distribution), canLink = direct)
                    verify()
                    SidecarJson.decodeFromString<ComputePrompt>(compute.upsell(reason.encode()))
                }
            }
            val cards = if (sheet == "enclave" || sheet == "task") {
                verify()
                SidecarJson.decodeFromString<List<ComputeEnclaveCard>>(device.enclaves().list())
                    .filter { (it.restartable || it.running) && it.indexer == (sheet == "enclave") }
            } else emptyList()
            val room = if (sheet == "enclave" && cards.isEmpty()) {
                verify()
                device.enclaves().indexerShape().also { check(it.isNotBlank()) }
            } else null
            val withOffers = if (sheet == "task" || sheet == "enclave" && cards.isEmpty()) {
                verify()
                val machines = readComputeMachines { device.enclaves().machines() }
                verify()
                val shapes = if (sheet == "enclave") listOfNotNull(room) else
                    (catalog.prices.enclaves.orEmpty().map { it.shape } + catalog.prices.summary.orEmpty().map { it.shape })
                        .distinct().filter { it.isNotBlank() }
                val connected = shapes.flatMap { shape ->
                    connectedEnclavePrices(device, sheet == "enclave", shape, verify)
                }
                verify()
                catalog.copy(prices = catalog.prices.copy(machines = machines, connected = connected))
            } else catalog
            val current = if (cards.any { it.running }) {
                verify()
                val balance = compute.balance()
                check(ComputeJson.refusal(balance) == null)
                SidecarJson.decodeFromString<ComputeReservations>(balance)
            } else reservations
            val next = prompt.takeIf { it.sheet.isNotEmpty() } ?: this.prompt?.takeIf { it.sheet == "storage" }
            copy(catalog = withOffers, reservations = current, action = action, prompt = next,
                cards = cards, indexerShape = room, review = null, disclosure = null, disclosureOpened = false)
        }
    }

    override fun subscribe(plan: String) {
        val selectedStore = store
        withDevice { device, verify ->
            val compute = device.compute()
            val fresh = ComputePlans.decode(compute.tiers())
            val reviewed = checkNotNull(catalog)
            val network = checkNotNull(access.teamNetworkId(device))
            check(fresh.matchesReview(reviewed, plan, network))
            verify()
            if (distribution == "play") {
                val play = checkNotNull(selectedStore)
                check(fresh.playOffer(plan, distribution, play.beta) != null)
                val owner = checkNotNull(access.teamSignIn(device))
                val enrollment = checkNotNull(access.memberEnrollment(device))
                val api = checkNotNull(owner.api())
                val result = play.purchase(fresh, plan, network, api, verify) {
                    visible && gate.open.value && store === play && access.sidecar.value === device &&
                        owner.current && enrollment.observationCurrent && sidecarSurfaceRuns(host.state.value)
                }
                verify()
                return@withDevice when (result) {
                    ComputeStoreResult.CREDITED -> copy(catalog = ComputePlans.decode(compute.tiers()), prompt = ComputePrompt("done"))
                    ComputeStoreResult.CANCELLED -> this
                    ComputeStoreResult.PENDING -> copy(prompt = ComputePrompt("pending"))
                }
            }
            check(fresh.subscribe(distribution, plan))
            val url = compute.subscribe(plan)
            if (url.isEmpty()) {
                verify()
                copy(catalog = ComputePlans.decode(compute.tiers()), prompt = ComputePrompt("done"))
            } else {
                copy(prompt = null, receipt = computeCheckoutReceipt(url))
            }
        }
    }

    override fun buy(amount: Long, method: String) {
        run { compute, verify ->
            val fresh = ComputePlans.decode(compute.tiers())
            val receipt = computePurchase(fresh, distribution, amount, method) { credits, asset ->
                verify()
                compute.buyCredits(credits, asset)
            }
            copy(catalog = fresh, receipt = receipt, prompt = receipt.invoice?.let { ComputePrompt("invoice") })
        }
    }

    override fun request() {
        run { compute, verify ->
            val fresh = ComputePlans.decode(compute.tiers())
            check(!fresh.mayBuy && fresh.current == catalog?.current && prompt?.sheet == "request")
            verify()
            compute.request(action)
            copy(prompt = ComputePrompt("sent"))
        }
    }

    override fun reserve(enclave: String, on: Boolean) {
        run { compute, verify ->
            val result = SidecarJson.decodeFromString<ComputeReserveReply>(compute.reserve(enclave, on))
            verify()
            if (result.unfunded) {
                val reason = ComputeReason("enclave", canBuy = catalog?.direct(distribution) == true, canLink = buyDataLinkAllowed(distribution))
                val offer = SidecarJson.decodeFromString<ComputePrompt>(compute.upsell(reason.encode()))
                copy(prompt = offer.takeIf { it.sheet.isNotEmpty() }, action = "enclave")
            } else {
                val balance = compute.balance()
                check(ComputeJson.refusal(balance) == null)
                copy(reservations = SidecarJson.decodeFromString<ComputeReservations>(balance))
            }
        }
    }

    /** T67 reads the selected seller again before it requests a native preview. */
    override fun preview(name: String, seller: ComputeSeller, reserve: Boolean, card: ComputeEnclaveCard?) {
        withDevice { device, verify ->
            check(prompt?.sheet in setOf("enclave", "task"))
            check(card == null || card in cards)
            val compute = device.compute()
            val fresh = ComputePlans.decode(compute.tiers())
            verify()
            if (reserve) {
                val balance = checkNotNull(readComputeBalance(compute.balance()))
                verify()
                if (balance.availableNanoUsd < seller.reserve) {
                    val reason = ComputeReason("enclave", canBuy = fresh.direct(distribution), canLink = buyDataLinkAllowed(distribution))
                    val next = SidecarJson.decodeFromString<ComputePrompt>(compute.upsell(reason.encode()))
                    check(next.sheet.isNotEmpty())
                    return@withDevice copy(catalog = fresh, prompt = next, cards = emptyList())
                }
            }
            val indexer = prompt?.sheet == "enclave"
            val room = if (indexer && card == null) {
                verify()
                device.enclaves().indexerShape().also { check(it == indexerShape) }
            } else null
            val currentPrices = if (card == null) {
                verify()
                val machines = readComputeMachines { device.enclaves().machines() }
                verify()
                fresh.prices.copy(machines = machines)
            } else fresh.prices
            val preview = currentPrices.preview(name, seller, indexer, reserve, card, room) {
                verify()
                device.enclaves().launchPlan(it)
            }
            verify()
            val notice = if (preview.terms.needsDisclosure) openDisclosure(device, preview.terms, verify) else null
            copy(catalog = fresh, prompt = ComputePrompt("review"), review = preview, disclosure = notice, disclosureOpened = false)
        }
    }

    /** Bind the signed disclosure to this member and exact launch preview. */
    private fun openDisclosure(device: Sidecar, terms: ComputeEnclaveTerms, verify: () -> Unit): ComputeLaunchDisclosure {
        val signIn = checkNotNull(access.teamSignIn(device))
        val enrollment = checkNotNull(access.memberEnrollment(device))
        val language = { app.resources.configuration.locales[0].toLanguageTag() }
        val tag = language()
        val source = NativePersonalDisclosures(
            device, checkNotNull(signIn.api()), checkNotNull(access.teamNetworkId(device)), enrollment, tag,
        ) { gate.open.value && visible && access.sidecar.value === device && signIn.current && language() == tag }
        verify()
        val receipt = source.review()
        val row = receipt.catalogue.rows.single { it.id == "enclave:" + terms.provider }
        check(row.asks && row.version == terms.version && row.canAcknowledge)
        return ComputeLaunchDisclosure(row.id, row.version, row.signedLabel, row.asksText, row.summary, row.exposed, row.privateLines) { acknowledge ->
            verify()
            receipt.apply(row, acknowledge) { source.current() }
        }
    }

    /** Viewing and acknowledging the disclosure are separate from launch. */
    override fun disclosure(shown: ComputeLaunchDisclosure, acknowledge: Boolean) {
        withDevice { _, verify ->
            check(shown === disclosure && prompt?.sheet == "review" && disclosureOpened == acknowledge)
            verify()
            shown.mark(acknowledge)
            if (acknowledge) copy(disclosure = null, disclosureOpened = false) else copy(disclosureOpened = true)
        }
    }

    /** The native launcher still requires kind 19 for the exact original preview. */
    override fun launch() {
        withDevice { device, verify ->
            check(disclosure == null && prompt?.sheet == "review")
            val original = checkNotNull(review)
            val enclaves = device.enclaves()
            verify()
            original.submit(enclaves::create, enclaves::start)
            copy(prompt = ComputePrompt("done"), review = null, cards = emptyList())
        }
    }

    internal fun checkoutOpened() {
        ui = ui.copy(receipt = null)
    }

    override fun dismiss() {
        if (ui.busy) return
        val action = ui.action.takeIf { ui.prompt?.sheet in setOf("tiers", "credits", "renewal", "request", "upgrade") }
        ui = ui.copy(prompt = null, action = "", estimate = null, estimatedBytes = null, receipt = null, failed = false,
            cards = emptyList(), indexerShape = null, review = null, disclosure = null, disclosureOpened = false)
        if (!action.isNullOrEmpty()) run { compute, _ -> compute.notNow(action); this }
    }
}
