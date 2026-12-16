package com.bringyour.network.autofill

import android.app.assist.AssistStructure
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.view.View
import android.view.autofill.AutofillId
import java.security.MessageDigest

/**
 * The window that asked for a fill, as [parseAutofillForm] reads it: each
 * window's views in order, under one root. Past the settings' view bound it
 * stops copying, so the parse sees one view too many and refuses the window.
 * Nothing of a view's text or value is copied.
 */
internal fun autofillNodesOf(structure: AssistStructure, settings: AutofillSettings): AutofillNode<AutofillId> {
    var count = 0
    fun copy(node: AssistStructure.ViewNode): AutofillNode<AutofillId> {
        count += 1
        val children = mutableListOf<AutofillNode<AutofillId>>()
        for (i in 0 until node.childCount) {
            if (settings.maxNodeCount < count) {
                break
            }
            children.add(copy(node.getChildAt(i)))
        }
        val html = node.htmlInfo
        return AutofillNode(
            id = node.autofillId,
            text = node.autofillType == View.AUTOFILL_TYPE_TEXT,
            visible = node.visibility == View.VISIBLE,
            hints = node.autofillHints?.toList().orEmpty(),
            htmlTag = html?.tag.orEmpty(),
            htmlAttributes = html?.attributes.orEmpty()
                .mapNotNull { pair -> pair.first?.let { it to pair.second.orEmpty() } }
                .toMap(),
            inputType = node.inputType,
            webDomain = node.webDomain,
            webScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) node.webScheme else null,
            children = children,
        )
    }
    val windows = mutableListOf<AutofillNode<AutofillId>>()
    for (i in 0 until structure.windowNodeCount) {
        if (settings.maxNodeCount < count) {
            break
        }
        windows.add(copy(structure.getWindowNodeAt(i).rootViewNode))
    }
    return AutofillNode(children = windows)
}

/**
 * The app that asked, as the platform signs it now: the SHA-256 of each
 * certificate signing its contents. Empty where the platform would not say,
 * as for a package this app cannot see, which no check takes for trusted.
 */
internal fun autofillRequesterOf(packageManager: PackageManager, packageName: String): AutofillRequester {
    val signers: List<Signature> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            info.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.toList().orEmpty()
        }
    }.getOrDefault(emptyList())
    return AutofillRequester(
        packageName = packageName,
        signingCertSha256 = signers.map { signer ->
            MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        },
    )
}
