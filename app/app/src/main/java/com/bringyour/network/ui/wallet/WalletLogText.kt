package com.bringyour.network.ui.wallet

// letters and digits in a run this long are an address, a key or a signature, never a word
private val keyText = Regex("[0-9A-Za-z]{32,}")

/**
 * An error's text for the log, without the addresses, keys and signatures in
 * it: some of the sdk's errors name the wallet, and a server's or a wallet's
 * own text can.
 */
internal fun walletLogText(text: String?): String = text.orEmpty().replace(keyText, "…")
