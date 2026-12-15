package com.bringyour.network.autofill

/**
 * A browser whose reported web domain the fill believes (question
 * android-ui-autofill-trusted-browsers): its package and the SHA-256 of each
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
    // The browsers whose web domain a fill believes. None by default: which
    // browsers, and from what source, is question
    // android-ui-autofill-trusted-browsers, and until it is answered no web
    // form is offered a fill.
    val trustedBrowsers: List<AutofillTrustedBrowser>,
    // The requesting window's views the parse reads. A window with more is
    // offered nothing: a form past this many views is not one the fill can
    // vouch for having read whole.
    val maxNodeCount: Int,
    // The fields one fill sets. A form with more is offered nothing.
    val maxFieldCount: Int,
    // The logins the chooser lists for one site; past this many the fill
    // refuses rather than show a part as the whole.
    val maxLoginCount: Int,
    // How long the fill waits for the app's Sidecar and its mail once the
    // person picked Fill with Burner: the app opened for it and opens its
    // Sidecar as any foreground does (owner decision 197).
    val sidecarWaitMillis: Long,
    // How long a chosen login's reads may take.
    val readWaitMillis: Long,
    // A login's one-time code with less than this left is not filled: the
    // site would see it end before the person sends the form.
    val codeMinRemainingMillis: Long,
) {
    companion object {
        fun default() = AutofillSettings(
            trustedBrowsers = emptyList(),
            maxNodeCount = 4_000,
            maxFieldCount = 16,
            maxLoginCount = 64,
            sidecarWaitMillis = 30_000,
            readWaitMillis = 20_000,
            codeMinRemainingMillis = 5_000,
        )
    }
}
