package com.bringyour.network.ui.account

import com.bringyour.network.ui.settings.PasswordSignIn
import com.bringyour.network.ui.settings.parseAuthMethods
import com.bringyour.network.ui.settings.passwordSignIns
import com.bringyour.network.utils.sdkStringListToList
import com.bringyour.sdk.NetworkUser

/**
 * The signed-in account as the screens draw it: the sdk's NetworkUser copied
 * once, off the main thread, since each of its fields and list items is a call
 * over JNI (factury crash/android A12). One per reading, equal to itself only:
 * a fetched account is shown again even with the same values, as the profile's
 * name field starts over from it.
 */
class NetworkUserUi(
    val networkName: String,
    val authTypes: List<String>,
    val authType: String,
    val userAuth: String?,
    // the sign-in methods the settings list (parseAuthMethods)
    val authMethods: List<String>,
    val passwordSignIns: List<PasswordSignIn>,
    // the email that signs in; empty when none does
    val emailSignIn: String,
)

internal fun networkUserUi(networkUser: NetworkUser) = NetworkUserUi(
    networkName = networkUser.networkName ?: "",
    authTypes = sdkStringListToList(networkUser.authTypes),
    authType = networkUser.authType ?: "",
    userAuth = networkUser.userAuth,
    authMethods = parseAuthMethods(networkUser),
    passwordSignIns = passwordSignIns(networkUser),
    emailSignIn = networkUser.emailSignIn() ?: "",
)
