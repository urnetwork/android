package com.bringyour.network.ui.account.storage

import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarGivenFolderCheck
import com.bringyour.sdk.SidecarGivenFolderFile
import com.bringyour.sdk.StringList
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * What the app fills in for the sdk about a folder on the phone. The sdk is
 * inert on the JVM (ScreenshotTest), so each of these keeps what it is given,
 * as the sdk's own does (sidecar_given_folders.go).
 */
@Implements(value = Sdk::class, isInAndroidSdk = false)
class ShadowSdkFolders {
    companion object {
        @JvmStatic
        @Implementation
        fun newStringList(): StringList = StringList()

        @JvmStatic
        @Implementation
        fun newSidecarGivenFolderCheck(): SidecarGivenFolderCheck = SidecarGivenFolderCheck()

        @JvmStatic
        @Implementation
        fun newSidecarGivenFolderFile(): SidecarGivenFolderFile = SidecarGivenFolderFile()
    }
}

@Implements(value = StringList::class, isInAndroidSdk = false)
class ShadowStringList {
    private val values = mutableListOf<String>()

    @Implementation
    fun add(value: String?) {
        values += value.orEmpty()
    }

    @Implementation
    fun get(index: Long): String = values[index.toInt()]

    @Implementation
    fun len(): Long = values.size.toLong()
}

@Implements(value = SidecarGivenFolderCheck::class, isInAndroidSdk = false)
class ShadowGivenFolderCheck {
    private var error = ""
    private var shown = ""

    @Implementation
    fun getErrorId(): String = error

    @Implementation
    fun setErrorId(errorId: String?) {
        error = errorId.orEmpty()
    }

    @Implementation
    fun getName(): String = shown

    @Implementation
    fun setName(name: String?) {
        shown = name.orEmpty()
    }
}

@Implements(value = SidecarGivenFolderFile::class, isInAndroidSdk = false)
class ShadowGivenFolderFile {
    private var error = ""
    private var file = -1

    @Implementation
    fun getErrorId(): String = error

    @Implementation
    fun setErrorId(errorId: String?) {
        error = errorId.orEmpty()
    }

    @Implementation
    fun getDescriptor(): Int = file

    @Implementation
    fun setDescriptor(descriptor: Int) {
        file = descriptor
    }
}
