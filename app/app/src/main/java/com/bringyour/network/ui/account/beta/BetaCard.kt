package com.bringyour.network.ui.account.beta

/*
 * What the beta's Play testing build shows, state by state (mmm/SIDECAR-BETA.md
 * §4, the "Beta build" column; the mockup's ?state=out|requested|admitted|
 * paused|guest, mmm design/sidecar-beta/index.html):
 *
 * - Account › Beta ([BetaCardUi]): the request card for an account that is not
 *   in; the waitlist with the place in line, the number waiting, the bar and
 *   its note, or the pause's reason line; a member's links for other devices,
 *   Send feedback and Leave the beta; the guest line and Create an account.
 * - The Burner and Bot tabs of an account that is not in ([BetaExplainerUi]):
 *   the explainer, with Request beta, the place, the pause or the guest line.
 *
 * A build without the test-channel switch (every production build; Q15), and a
 * plan read that does not carry the program (Q3), show none of it.
 */

/** A member's row for another device (the mockup's member state). */
enum class BetaLinkPlatform(
    // the link_tapped event's platform (the sdk's EarlyAccessLinkPlatform*);
    // ur.io/app is no beta link, so it sends none
    val eventPlatform: String?,
) {
    // TestFlight: iPhone, iPad and Mac
    APPLE("ios"),

    // Google Play testing
    ANDROID("android"),

    // ur.io/app's beta mode, which members on the desktop apps use (Q12): not
    // a beta build, nothing to install
    WEB(null),
}

data class BetaLink(
    val platform: BetaLinkPlatform,
    val url: String,
)

/** Account › Beta's card. */
sealed interface BetaCardUi {
    // nothing about the beta: a production build, or a plan read that does
    // not carry the program
    data object Hidden : BetaCardUi

    // the guest line and Create an account (Q18)
    data object Guest : BetaCardUi

    // Join the beta: what Burner and Bot are, the channel line and Request beta
    data class Request(val dailyAdmit: Int?) : BetaCardUi

    // on the waitlist: the place when the counts fit, the request date when
    // known, and the pause's reason line while adding is paused
    data class Waiting(
        val place: BetaPlace?,
        val requestTimeMillis: Long,
        val paused: BetaPauseReason?,
        val addingPaused: Boolean = paused != null,
        val dailySelections: Boolean = true,
    ) : BetaCardUi

    // in the beta: the rows for the account's other devices, Send feedback and
    // Leave the beta
    data class Member(
        val links: List<BetaLink>,
    ) : BetaCardUi
}

/** ur.io/app, where beta mode turns on for members without a beta build. */
const val BETA_WEB_APP_URL = "https://ur.io/app"

/**
 * The card for this build and account: [testChannel] is the build's switch
 * (BetaChannel), [state] the last plan read's `early_access.sidecar`.
 */
fun betaCard(testChannel: Boolean, state: EarlyAccessState): BetaCardUi {
    if (!testChannel) {
        return BetaCardUi.Hidden
    }
    return when (state.view) {
        EarlyAccessView.HIDDEN -> BetaCardUi.Hidden
        EarlyAccessView.GUEST -> BetaCardUi.Guest
        EarlyAccessView.REQUEST -> BetaCardUi.Request(
            // Android's plural resources accept an Int. Never round or invent a count.
            dailyAdmit = state.dailyAdmit?.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt(),
        )
        EarlyAccessView.WAITING,
        EarlyAccessView.PAUSED -> BetaCardUi.Waiting(
            place = state.place,
            requestTimeMillis = state.requestTimeMillis,
            // Only a recognized pause reason has approved copy.
            paused = if (state.paused) state.pauseReason else null,
            addingPaused = state.paused,
            dailySelections = state.dailyAdmit != 0L,
        )
        EarlyAccessView.ADMITTED -> BetaCardUi.Member(memberLinks(state))
    }
}

/**
 * The rows for a member's other devices, as the TestFlight build lists them
 * (parity, G9): TestFlight and Play testing when the server sent their links
 * (only ever to a member, Q14), and ur.io/app always. A desktop link gets no
 * row: no desktop beta build ships (Q12).
 */
fun memberLinks(state: EarlyAccessState): List<BetaLink> = buildList {
    if (state.testflightUrl.isNotEmpty()) {
        add(BetaLink(BetaLinkPlatform.APPLE, state.testflightUrl))
    }
    if (state.playUrl.isNotEmpty()) {
        add(BetaLink(BetaLinkPlatform.ANDROID, state.playUrl))
    }
    add(BetaLink(BetaLinkPlatform.WEB, BETA_WEB_APP_URL))
}

/** Which tab an explainer stands in for. */
enum class BetaArea {
    BURNER,
    BOT,
}

/** A Burner or Bot tab while the account is not in the beta. */
sealed interface BetaExplainerUi {
    // You need to be in the beta to turn it on, over Request beta
    data object Request : BetaExplainerUi

    // the guest line, over Create an account
    data object Guest : BetaExplainerUi

    // the waitlist line with the short place form when the counts fit
    data class Waiting(
        val place: BetaPlace?,
        val paused: BetaPauseReason?,
        val addingPaused: Boolean = paused != null,
        val dailySelections: Boolean = true,
    ) : BetaExplainerUi

    // the account is in, and the server's sidecar availability is not open
    // for it (yet): the sidecar's own "not available" words
    data object NotAvailable : BetaExplainerUi
}

/**
 * The explainer for the account's state. A hidden state has none: the tabs are
 * then not in the bar at all (the sdk's shell).
 */
fun betaExplainer(state: EarlyAccessState): BetaExplainerUi? = when (state.view) {
    EarlyAccessView.HIDDEN -> null
    EarlyAccessView.GUEST -> BetaExplainerUi.Guest
    EarlyAccessView.REQUEST -> BetaExplainerUi.Request
    EarlyAccessView.WAITING,
    EarlyAccessView.PAUSED -> BetaExplainerUi.Waiting(
        place = state.place,
        paused = if (state.paused) state.pauseReason else null,
        addingPaused = state.paused,
        dailySelections = state.dailyAdmit != 0L,
    )
    EarlyAccessView.ADMITTED -> BetaExplainerUi.NotAvailable
}

/**
 * The beta's four closed-schema events, each with surface `build` (spec §10;
 * G11): no identifier and no free text. The sdk's constructors build them.
 */
sealed interface BetaEvent {
    // the request card was presented, once per presentation
    data object CardShown : BetaEvent

    // Request beta was tapped
    data object Requested : BetaEvent

    // the account left the waitlist or the beta
    data class Left(val fromBeta: Boolean) : BetaEvent

    // a member opened a beta link
    data class LinkTapped(val platform: String) : BetaEvent
}
