package com.bringyour.network.autofill

/**
 * A browser whose reported web domain the fill believes (QD-1829,
 * AutofillPrivilegedBrowsers): its package and the SHA-256 of each
 * certificate that signs it now, as lowercase hex without separators. A
 * browser is believed only while every certificate signing it is one of
 * these.
 */
data class AutofillTrustedBrowser(
    val packageName: String,
    val signingCertSha256: Set<String>,
)

/**
 * What Burner's fill is held to (QD-702: no limit is a constant). Its
 * defaults are [default]'s alone.
 */
data class AutofillSettings(
    // The browsers whose web domain a fill believes. None by default, so a
    // fill given no list believes no browser; the app's settings
    // (autofillAppSettings) carry QD-1829's pinned privileged-browser list.
    val trustedBrowsers: List<AutofillTrustedBrowser>,
    // The requesting window's views the parse reads. A window with more is
    // offered nothing: a form past this many views is not one the fill can
    // vouch for having read whole.
    val maxNodeCount: Int,
    // The fields one fill sets. A form with more is offered nothing.
    val maxFieldCount: Int,
    // The logins or addresses in one page of a chooser. A longer list goes
    // on as it scrolls, and narrows by what the person types.
    val maxLoginCount: Int,
    // What a chooser's search asks for: this much of what the person typed,
    val maxSearchChars: Int,
    // once they paused for this long.
    val searchWaitMillis: Long,
    // How long the fill waits for the app's Sidecar and its mail once the
    // person picked Fill with Burner (QD-1705).
    val sidecarWaitMillis: Long,
    // A cold chooser can briefly await a current rollout. It opens no window while waiting.
    val chooserWaitMillis: Long,
    // Overall OS grant, including a cold start and the person's selection.
    val fillWindowMillis: Long,
    // Size of an inline WebAuthn request and its credential allow or exclude list.
    val maxPasskeyRequestChars: Int,
    val maxPasskeyCredentialCount: Int,
    // The SDK draws each sign-up password across all four classes.
    val generatedPasswordLength: Int,
    // How long a chosen login's reads may take.
    val readWaitMillis: Long,
    // A login's one-time code with less than this left is not filled: the
    // site would see it end before the person sends the form.
    val codeMinRemainingMillis: Long,
    // A native app's fill (QD-1828) asks the picked login's sites, in its
    // order, whether they let the app use their logins, until one does. A
    // login naming more sites than this is asked of its first ones alone.
    val maxAppSiteCount: Int,
    // How long the whole of that asking may take once the person picked a
    // login; past it nothing fills.
    val appCheckWaitMillis: Long,
    // One site's assetlinks.json: how long its connection may take to open,
    val appLinkConnectMillis: Int,
    // how long any one read of it may stall,
    val appLinkReadMillis: Int,
    // how long the whole fetch may take,
    val appLinkFetchMillis: Long,
    // how many bytes it may have (a longer file proves nothing),
    val appLinkMaxByteCount: Int,
    // and how many statements (a longer list proves nothing).
    val appLinkMaxStatementCount: Int,
) {
    companion object {
        fun default() = AutofillSettings(
            trustedBrowsers = emptyList(),
            maxNodeCount = 4_000,
            maxFieldCount = 16,
            maxLoginCount = 64,
            maxSearchChars = 64,
            searchWaitMillis = 250,
            sidecarWaitMillis = 30_000,
            chooserWaitMillis = 1_500,
            fillWindowMillis = 120_000,
            maxPasskeyRequestChars = 65_536,
            maxPasskeyCredentialCount = 128,
            generatedPasswordLength = 24,
            readWaitMillis = 20_000,
            codeMinRemainingMillis = 5_000,
            maxAppSiteCount = 4,
            appCheckWaitMillis = 30_000,
            appLinkConnectMillis = 5_000,
            appLinkReadMillis = 5_000,
            appLinkFetchMillis = 10_000,
            appLinkMaxByteCount = 262_144,
            appLinkMaxStatementCount = 1_024,
        )
    }
}
