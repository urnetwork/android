package com.bringyour.network.ui.burner.compose

import com.bringyour.network.ui.burner.BurnerMailSettings

/**
 * What writing and sending a message is held to (QD-702: no limit is a
 * constant). Its defaults are [default]'s alone.
 */
data class BurnerComposeSettings(
    // how the screens hold the sdk's mail, and how a message reads
    val mail: BurnerMailSettings,
    // how long typing rests before the message is checked: 600 ms, since each
    // check builds the whole message
    val checkDelayMillis: Long,
    // the most addresses one message names: 100, the core's own bound
    val recipientMaxCount: Int,
    // the longest address: 254 bytes, the core's own bound
    val addressMaxByteCount: Int,
    // the most characters read out of one paste into a field of addresses:
    // 30,000, room for every address one message names
    val recipientTextMaxCharCount: Int,
    // the longest subject: 512 bytes, the core's own bound
    val subjectMaxByteCount: Int,
    // the longest text: 200,000 characters, more than anyone types, and as
    // much as the field draws without stalling the phone. The core takes 8 MiB
    val textMaxCharCount: Int,
    // the most of the message being answered that is quoted: 20,000 characters
    val quoteMaxCharCount: Int,
    // the sent messages the Outbox keeps, the newest: 20. What was not sent
    // stays until the person discards it
    val sentMaxCount: Int,
) {
    companion object {
        fun default() = BurnerComposeSettings(
            mail = BurnerMailSettings.default(),
            checkDelayMillis = 600,
            recipientMaxCount = 100,
            addressMaxByteCount = 254,
            recipientTextMaxCharCount = 30_000,
            subjectMaxByteCount = 512,
            textMaxCharCount = 200_000,
            quoteMaxCharCount = 20_000,
            sentMaxCount = 20,
        )
    }
}
