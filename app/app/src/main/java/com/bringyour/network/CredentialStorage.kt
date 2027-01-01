package com.bringyour.network

import android.content.Context
import android.os.UserManager

/**
 * Whether the user has unlocked the phone since it started. Until then only
 * device protected storage can be read, and the app's state is in credential
 * encrypted storage.
 */
internal fun Context.isCredentialStorageUnlocked(): Boolean = runCatching {
    getSystemService(UserManager::class.java)?.isUserUnlocked == true
}.getOrDefault(false)
