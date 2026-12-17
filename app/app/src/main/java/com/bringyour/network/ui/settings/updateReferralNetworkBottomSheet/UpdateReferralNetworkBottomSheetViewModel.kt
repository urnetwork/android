package com.bringyour.network.ui.settings.updateReferralNetworkBottomSheet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * The update referral network sheet's own state: the code field, its
 * supporting line and the unlink alert. Linking and unlinking, their gate and
 * their outcomes are the sdk's ReferralCodeViewController's, through
 * ReferralCodeViewModel (owner 2026-12-08: "Fix now, through the SDK").
 */
@HiltViewModel
class UpdateReferralNetworkBottomSheetViewModel @Inject constructor(): ViewModel() {

    private val _referralCode = mutableStateOf(TextFieldValue(""))
    val referralCode: TextFieldValue get() = _referralCode.value
    val setReferralCode: (TextFieldValue) -> Unit = { _referralCode.value = it }

    var codeInputSupportingText by mutableStateOf("")
        private set

    val setCodeInputSupportingText: (String) -> Unit = { text ->
        codeInputSupportingText = text
    }

    var displayUnlinkAlert by mutableStateOf(false)
        private set

    val setDisplayUnlinkAlert: (Boolean) -> Unit = { display ->
        displayUnlinkAlert = display
    }
}
