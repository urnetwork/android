package com.bringyour.network.ui.feedback

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.ForegroundDeviceControllerOwner
import com.bringyour.network.TAG
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.FeedbackViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FeedbackViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
): ViewModel(), DefaultLifecycleObserver {

    /**
     * The reason a campaign feedback link pre-selected ("what got in the way"
     * buttons in the not-activated email); reported with the feedback event.
     */
    var prefillReason by mutableStateOf("")
        private set

    /**
     * The answer the email link that opened the form carried (its why=), sent
     * with the next feedback as its email reason, so the server stores it with
     * the feedback (the sdk sends only the emails' reason ids, never free
     * text), and cleared once a feedback is sent unless a newer link set
     * another (Sdk.feedbackEmailReasonAfterSend). Main thread only.
     */
    private var emailReason = ""

    /**
     * A campaign feedback link (ur.io/f/<token>?r=n|why=x) parked its values
     * on the application; resolve the token with the server and pre-fill the
     * rating or reason once, then drop the pending value.
     */
    fun consumeFeedbackPrefill() {
        val app = appContext as? com.bringyour.network.MainApplication ?: return
        val prefill = app.pendingFeedbackPrefill.value ?: return
        app.pendingFeedbackPrefill.value = null
        // the link's own answer: the token's reason below is blank for some
        // re-engagement answers the landing page already resolved
        emailReason = prefill.reason
        val api = deviceManager.device?.api ?: return
        api.onboardingFeedbackToken(prefill.token, prefill.rating.toLong(), prefill.reason) { result, err ->
            if (err != null || result == null || !result.ok) {
                Log.i(TAG, "feedback prefill token not accepted: ${err?.message ?: result?.error}")
                return@onboardingFeedbackToken
            }
            val rating = result.rating.toInt()
            val reason = result.reason ?: ""
            viewModelScope.launch {
                if (0 < rating) {
                    setStarCount(rating)
                }
                prefillReason = reason
            }
        }
    }

    private var feedbackVc: FeedbackViewController? = null
    private var isSendingSub: Sub? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null
    private val processLifecycle = ProcessLifecycleOwner.get().lifecycle
    private val controllerOwner =
        ForegroundDeviceControllerOwner<DeviceLocal, FeedbackViewController>(
            open = { openFeedbackViewController(it) },
            close = { device, vc -> closeFeedbackViewController(device, vc) },
        )

    private val _includeLogs = MutableStateFlow<Boolean>(false)
    val includeLogs: StateFlow<Boolean> = _includeLogs.asStateFlow()

    val toggleIncludeLogs: () -> Unit = {
        val currentIncludeLogs = _includeLogs.value
        _includeLogs.value = !currentIncludeLogs
    }

    // the api send, then the optional log upload; the feedback counts as sent once the api accepts it.
    // What goes out, and whether the answer is a success, are the sdk's rules: no rating goes out as
    // star_count 0, and a send is accepted only with a result and no error.
    private val sender = FeedbackSender { text, stars, done ->
        val device = deviceManager.device
        val api = device?.api ?: return@FeedbackSender false

        val reason = prefillReason
        val sentEmailReason = emailReason
        // null only for a form with nothing to send, which Send never offers
        val feedbackArgs = Sdk.feedbackSendArgsForForm(text, stars.toLong(), sentEmailReason)
            ?: return@FeedbackSender false
        val sentStarCount = feedbackArgs.starCount.toInt()

        api.sendFeedback(feedbackArgs) { result, err ->
            val errorKind = Sdk.feedbackSendErrorKindFor(
                result,
                err?.let { it.message ?: it.toString() } ?: "",
            )
            if (errorKind.isNotEmpty()) {
                Log.i(TAG, "error sending feedback: $errorKind ${err?.message}")
                // a send whose outcome is unknown may have arrived: a second is a second feedback
                done(
                    if (ApiErrorClassifier.sdk.classify(err)?.outcomeUnknown == true) {
                        FeedbackSendResult.Unconfirmed
                    } else {
                        FeedbackSendResult.Failed
                    }
                )
                return@sendFeedback
            }

            // the email's answer went with this feedback; a newer link's stays for the next one
            viewModelScope.launch {
                emailReason = Sdk.feedbackEmailReasonAfterSend(emailReason, sentEmailReason)
            }

            com.bringyour.network.analytics.ClientEvents.feedbackSubmitted(
                rating = sentStarCount,
                reason = reason,
                text = text,
            )

            if (_includeLogs.value) {
                Log.i(TAG, "feedback id is: ${result.feedbackId.string()}")
                // the sdk returns an error when it cannot start the upload (its
                // log directory unreadable), which gomobile throws: the feedback
                // is sent, so the send finishes without its logs (Play Android
                // vitals, 60 days to 12-01: DeviceLocal.uploadLogs proxyerror)
                try {
                    device.uploadLogs(result.feedbackId.string()) { _, uploadError ->
                        if (uploadError != null) {
                            Log.i(TAG, "error uploading logs: ${uploadError.message}")
                        }
                        done(FeedbackSendResult.Sent)
                    }
                } catch (e: Exception) {
                    Log.i(TAG, "could not start uploading logs: ${e.message}")
                    done(FeedbackSendResult.Sent)
                }
            } else {
                done(FeedbackSendResult.Sent)
            }
        }
        true
    }

    private val sendFlow = FeedbackSendFlow(
        sender = sender,
        post = { block -> viewModelScope.launch { block() } },
    )

    val feedbackMsg: TextFieldValue
        get() = sendFlow.message

    val starCount: Int
        get() = sendFlow.starCount

    val sendStatus: FeedbackSendStatus
        get() = sendFlow.status

    val isSendEnabled: Boolean
        get() = sendFlow.isSendEnabled

    val setStarCount: (Int) -> Unit = { count ->
        sendFlow.updateStarCount(count)
    }

    val setFeedbackMsg: (TextFieldValue) -> Unit = { msg ->
        sendFlow.updateMessage(msg)
    }

    var promptSolanaReview by mutableStateOf(false)
        private set

    val setPromptSolanaReview: (Boolean) -> Unit = {
        promptSolanaReview = it
    }

    /** `onSent` runs (the thank-you overlay) only once the send succeeded. */
    fun sendFeedback(onSent: () -> Unit) {
        sendFlow.submit(onSent)
    }

    private fun addIsSendingListener(vc: FeedbackViewController) {
        isSendingSub = vc.addIsSendingFeedbackListener { isSending ->
            viewModelScope.launch {
                if (feedbackVc !== vc) {
                    return@launch
                }
                sendFlow.controllerSending = isSending
            }
        }
    }

    init {
        processLifecycle.addObserver(this)
        controllerOwner.setForeground(
            processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            viewModelScope.launch {
                controllerOwner.setDevice(device)
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        controllerOwner.setForeground(true)
        consumeFeedbackPrefill()
    }

    override fun onStop(owner: LifecycleOwner) {
        controllerOwner.setForeground(false)
    }

    private fun openFeedbackViewController(device: DeviceLocal): FeedbackViewController {
        val vc = device.openFeedbackViewController()
        feedbackVc = vc
        addIsSendingListener(vc)
        vc.start()
        return vc
    }

    private fun closeFeedbackViewController(
        device: DeviceLocal,
        vc: FeedbackViewController,
    ) {
        isSendingSub?.close()
        isSendingSub = null
        vc.stop()
        device.closeViewController(vc)
        if (feedbackVc === vc) {
            feedbackVc = null
        }
    }

    override fun onCleared() {
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
        processLifecycle.removeObserver(this)
        controllerOwner.close()
        super.onCleared()
    }

}
