package com.bringyour.network.sidecar

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.os.SystemClock
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** The play flavor's account picker: Google Play services' AuthorizationClient (CO-35), which gives a token for one call and no refresh token. */
internal fun sidecarAccountAuthorizer(context: Context): AccountAuthorizer? =
    GoogleAccountAuthorizer(context.applicationContext)

private class GoogleAccountAuthorizer(private val context: Context) : AccountAuthorizer {
    override fun authorize(request: AccountRequest): AccountAnswer {
        val client = Identity.getAuthorizationClient(context)
        val asked = AuthorizationRequest.builder().setRequestedScopes(request.scopes.map(::Scope))
        if (request.account.isNotEmpty()) asked.setAccount(Account(request.account, GOOGLE_ACCOUNT_TYPE))
        val result = try {
            Tasks.await(client.authorize(asked.build()), ANSWER_MILLIS, TimeUnit.MILLISECONDS)
        } catch (e: ExecutionException) {
            if (isAccountMissing(e.cause)) return AccountAnswer.AccountMissing
            throw e
        }
        return when {
            !result.hasResolution() -> tokenOf(result)
            request.interactive -> tokenOf(askPerson(client, result))
            else -> AccountAnswer.ConsentRequired
        }
    }

    // Google's own page over the app, which only the person answers
    private fun askPerson(client: AuthorizationClient, result: AuthorizationResult): AuthorizationResult {
        val deadline = SystemClock.elapsedRealtime() + CONSENT_MILLIS
        val answer = result.pendingIntent?.let { SidecarPresenceCeremonies.run(context, it, deadline) }
        if (answer == null || answer.resultCode != Activity.RESULT_OK) throw ConnectLeft()
        return client.getAuthorizationResultFromIntent(answer.data)
    }

    private fun tokenOf(result: AuthorizationResult) =
        AccountAnswer.Token(result.accessToken ?: throw ConnectLeft(), result.grantedScopes)

    private fun isAccountMissing(cause: Throwable?): Boolean =
        cause is ApiException && (cause.statusCode == CommonStatusCodes.INVALID_ACCOUNT || cause.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED)

    private companion object {
        const val GOOGLE_ACCOUNT_TYPE = "com.google"
        const val ANSWER_MILLIS = 30_000L
        const val CONSENT_MILLIS = 5 * 60 * 1000L
    }
}
