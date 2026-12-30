package com.bringyour.network.ui.settings

import com.bringyour.sdk.Api
import com.bringyour.sdk.GenerateSeedphraseArgs
import com.bringyour.sdk.RegenerateSeedphraseArgs

/**
 * The recovery phrase actions' session on the signed-in device's api, owned
 * by the app rather than a screen (MainApplication.seedphraseActions): a
 * Regenerate answered after Settings closed still shows its phrase when
 * Settings opens again, since the phrase it replaced no longer works (owner
 * decision 8). Answers are read off the sdk's objects where they arrive and
 * [post]ed to the main thread.
 */
class AppSeedphraseSession(
    private val apiOf: () -> Api?,
    private val networkIdOf: () -> String?,
    private val post: (() -> Unit) -> Unit,
) : SeedphraseSession {
    override fun hasNetworkCredential(): Boolean = apiOf()?.hasNetworkCredential() == true

    override fun networkId(): String? = networkIdOf()

    override fun generate(done: (SeedphraseAnswer) -> Unit) {
        val api = apiOf() ?: return done(SeedphraseAnswer.NoApi)
        api.generateSeedphrase(GenerateSeedphraseArgs()) { result, err ->
            val answer = seedphraseAnswerOf(err, result?.error?.let { it.message ?: "" }, result?.seedphrase)
            post { done(answer) }
        }
    }

    override fun regenerate(done: (SeedphraseAnswer) -> Unit) {
        val api = apiOf() ?: return done(SeedphraseAnswer.NoApi)
        api.regenerateSeedphrase(RegenerateSeedphraseArgs()) { result, err ->
            val answer = seedphraseAnswerOf(err, result?.error?.let { it.message ?: "" }, result?.seedphrase)
            post { done(answer) }
        }
    }

    override fun hasSeedphrase(done: (Boolean?) -> Unit) {
        val api = apiOf() ?: return done(null)
        api.getNetworkUser { result, err ->
            val has = if (err == null && result?.error == null) {
                result?.networkUser?.let { parseAuthMethods(it).contains("seedphrase") }
            } else {
                null
            }
            post { done(has) }
        }
    }
}
