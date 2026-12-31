package com.bringyour.network.ui.burner.tools

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.account.cloud.CloudEntry
import com.bringyour.network.ui.account.cloud.CloudSetupEntry
import com.bringyour.network.ui.account.cloud.CloudSetupScreen
import com.bringyour.network.ui.account.storage.StoragePairScreen
import com.bringyour.network.ui.account.team.idTextOf
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarResultCallback
import com.bringyour.sdk.SidecarStorage
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import kotlin.coroutines.resume

/** A regular app activity reached only after the authentication window releases its grant. */
@AndroidEntryPoint
class BurnerSetupActivity : ComponentActivity() {
    @Inject lateinit var gate: SidecarAppGate

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!gate.open.value || intent.action !in setOf(PAIR, INDEXER)) {
            finish()
            return
        }
        setContent {
            val open by gate.open.collectAsState()
            if (!open) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }
            URNetworkTheme {
                if (intent.action == PAIR) {
                    StoragePairScreen(onBack = { finish() }, onChooseStore = burnerStoreAction())
                } else {
                    StoreSetupScreen(onBack = { finish() })
                }
            }
        }
    }

    companion object {
        private const val PAIR = "com.bringyour.network.setup.PAIR"
        private const val INDEXER = "com.bringyour.network.setup.INDEXER"

        fun openPair(context: Context) = open(context, PAIR)
        fun openIndexer(context: Context) = open(context, INDEXER)

        private fun open(context: Context, action: String) {
            context.startActivity(Intent(context, BurnerSetupActivity::class.java).setAction(action))
        }
    }
}

/** A visit's challenge answer identifies a particular receiver. Names never authorize a write. */
@Serializable
internal class BurnerStoreCandidate(
    @SerialName("sidecar_id") val id: String,
    val name: String = "",
    @SerialName("free_bytes") val freeBytes: Long,
) {
    companion object {
        fun parse(json: String): BurnerStoreCandidate? = runCatching {
            val candidate = Json.decodeFromString<BurnerStoreCandidate>(json)
            require(candidate.freeBytes > 0)
            BurnerStoreCandidate(requireNotNull(idTextOf(candidate.id)), candidate.name, candidate.freeBytes)
        }.getOrNull()
    }
}

/** The storage SDK checks live Owner standing on a local store on each call, before probing or designating. */
internal class BurnerStoreVisit(
    private val sidecar: Sidecar,
    private val enrollment: SidecarMemberEnrollment,
    private val signedIn: () -> Boolean,
) {
    fun current(): Boolean = signedIn() && enrollment.observationCurrent

    private suspend fun read(start: (SidecarStorage, SidecarResultCallback) -> Unit): String? =
        withContext(Dispatchers.IO) {
            try {
                if (!current() || !enrollment.verifiedForRead()) return@withContext null
                val storage = sidecar.storage() ?: return@withContext null
                val result = suspendCancellableCoroutine<String?> { reply ->
                    if (!current()) {
                        reply.resume(null)
                    } else {
                        start(storage) { answer, error ->
                            if (reply.isActive) reply.resume(if (error == null && answer?.ok == true) answer.value.orEmpty() else null)
                        }
                    }
                }
                result?.takeIf { current() && enrollment.verifiedForRead() && current() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    suspend fun allowed(): Boolean = read { storage, callback -> storage.canSetUpMailStore(callback) } != null

    suspend fun candidate(): BurnerStoreCandidate? =
        read { storage, callback -> storage.getMailStoreReceiver(callback) }?.let(BurnerStoreCandidate::parse)

    suspend fun confirm(candidate: BurnerStoreCandidate): Boolean = read { storage, callback ->
        storage.setMailStoreReceiver(Sdk.parseId(candidate.id), callback)
    } != null
}

/** Hide the Owner action on every sign-in or enrollment change until that generation qualifies. */
@HiltViewModel
internal class BurnerStoreViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val ready = MutableStateFlow<BurnerStoreVisit?>(null)
    val visit = ready.asStateFlow()

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) {
                _, _, _, _ -> Unit
            }.collectLatest {
                ready.value = null
                val sidecar = access.sidecar.value ?: return@collectLatest
                val signIn = access.teamSignIn(sidecar) ?: return@collectLatest
                fun current() = access.sidecar.value === sidecar && signIn.current && sidecarSurfaceRuns(host.state.value)
                if (!current()) return@collectLatest
                val enrollment = withContext(Dispatchers.IO) { access.memberEnrollment(sidecar) } ?: return@collectLatest
                val next = BurnerStoreVisit(sidecar, enrollment, ::current)
                if (next.allowed() && next.current()) ready.value = next
            }
        }
    }
}

@Composable
internal fun burnerStoreAction(model: BurnerStoreViewModel = hiltViewModel()): (() -> Unit)? {
    val visit by model.visit.collectAsState()
    val session = visit ?: return null
    val context = LocalContext.current
    return { if (session.current()) BurnerSetupActivity.openIndexer(context) }
}

@Composable
internal fun StoreSetupScreen(onBack: () -> Unit, model: BurnerStoreViewModel = hiltViewModel()) {
    val visit by model.visit.collectAsState()
    val session = visit
    var cloud by remember(session) { mutableStateOf(false) }
    if (cloud && session != null && session.current()) {
        CloudSetupScreen(viewModel = hiltViewModel(), entry = CloudEntry.STORE, onBack = { cloud = false })
        return
    }
    val scope = rememberCoroutineScope()
    var candidate by remember(session) { mutableStateOf<BurnerStoreCandidate?>(null) }
    var loading by remember(session) { mutableStateOf(session != null) }
    var confirming by remember(session) { mutableStateOf(false) }
    var complete by remember(session) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(session) {
        if (session != null && complete == null) {
            candidate = session.candidate()
            loading = false
        }
    }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(KitSpace.edge),
            verticalArrangement = Arrangement.spacedBy(KitSpace.m),
        ) {
            Text(stringResource(R.string.burner_provider_store_title), style = KitType.heading)
            Text(stringResource(R.string.burner_provider_store_explain))
            val target = candidate
            when {
                complete == true -> Text(stringResource(R.string.burner_provider_store_done))
                complete == false -> Text(stringResource(R.string.burner_provider_store_refused))
                session == null -> Text(stringResource(R.string.burner_provider_store_restricted))
                loading -> Text(stringResource(R.string.burner_autofill_opening))
                target == null -> Text(stringResource(R.string.burner_provider_store_unavailable))
                else -> {
                    Text(target.name.ifBlank { target.id })
                    Text(target.id)
                    Text(stringResource(R.string.burner_provider_store_free, Formatter.formatFileSize(LocalContext.current, target.freeBytes)))
                    if (confirming) {
                        Text(stringResource(R.string.burner_provider_store_warning))
                        KitButton(KitAction(stringResource(R.string.burner_provider_store_confirm)) {
                            if (!loading && session.current()) {
                                loading = true
                                scope.launch {
                                    val done = session.confirm(target)
                                    if (session.current()) complete = done
                                    loading = false
                                }
                            }
                        }, KitWeight.Primary)
                    } else {
                        val choice = stringResource(R.string.burner_provider_store_choice, target.name.ifBlank { target.id })
                        KitButton(KitAction(choice) { confirming = true }, KitWeight.Primary)
                    }
                }
            }
            if (session != null && !loading && complete == null) {
                CloudSetupEntry(onOpen = { cloud = true })
            }
            KitButton(KitAction(stringResource(R.string.cancel), onClick = onBack), KitWeight.Text)
        }
    }
}
