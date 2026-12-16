package com.bringyour.network.ui.introduction

/**
 * What Skip does on an onboarding page (mmm/onboarding/PLAN.md "THE IN-APP
 * OFFER SCREEN"): everyone lands on the final offer page once; from the offer
 * page itself, and for the in-app holdout, Skip leaves the flow.
 */
object IntroSkip {
    enum class Action { GO_TO_OFFER, DISMISS }

    fun decide(currentRoute: String, offerHoldout: Boolean): Action {
        // the offer page's route name from its serializer, not its KClass (kotlin-reflect)
        val onOffer = currentRoute.contains(com.bringyour.network.ui.IntroRoute.IntroductionOffer.serializer().descriptor.serialName)
        return if (offerHoldout || onOffer) Action.DISMISS else Action.GO_TO_OFFER
    }
}
