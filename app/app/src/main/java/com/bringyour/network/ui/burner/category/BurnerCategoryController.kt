package com.bringyour.network.ui.burner.category

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerHomeSettings
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerSource

internal interface BurnerCategoryController : BurnerSource {
    fun book(answer: (BurnerRead<BurnerBook>) -> Unit)
    fun preview(label: String, limit: Int, answer: (BurnerRead<CategoryPreview>) -> Unit)
    fun secret(entryId: String, field: CategoryField, sinceMillis: Long, answer: (BurnerRead<CategorySecret?>) -> Unit)
    fun write(change: CategoryChange, answer: (CategoryWrite) -> Unit)
}

internal data class CategorySettings(val home: BurnerHomeSettings, val inboxPreviewCount: Int) {
    companion object {
        fun default() = CategorySettings(home = BurnerHomeSettings.default(), inboxPreviewCount = 3)
    }
}

internal data class CategoryPreview(val unread: BurnerCount?, val latest: List<CategoryMessage>)

internal data class CategoryMessage(val id: String, val sender: String, val subject: String, val unread: Boolean) {
    override fun toString(): String = "CategoryMessage"
}

internal enum class CategoryField { PASSWORD, NOTES, CODE }

/** Only the field the person asked to see. */
internal class CategorySecret(val text: String, val expiresMillis: Long = 0) {
    override fun toString(): String = "CategorySecret"
}

internal sealed interface CategoryChange {
    class Create(val site: String) : CategoryChange
    class Pause(val label: String, val paused: Boolean) : CategoryChange
    class Burn(val label: String) : CategoryChange

    /** Null omits the field, including a password the person left alone. */
    class Login(
        val entryId: String?,
        val address: String? = null,
        val site: String? = null,
        val username: String? = null,
        val password: String? = null,
        val notes: String? = null,
    ) : CategoryChange
}

internal data class CategoryCreated(
    val label: String,
    val address: String,
    val coverageCopy: String,
    val noVaultEntry: Boolean,
)

internal data class CategoryWrite(val answer: SidecarAnswer, val created: CategoryCreated? = null)
