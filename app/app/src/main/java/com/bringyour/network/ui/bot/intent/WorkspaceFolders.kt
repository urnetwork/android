package com.bringyour.network.ui.bot.intent

import com.bringyour.sdk.Sidecar
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import java.io.File
import javax.inject.Inject

/**
 * Supply only directories whose current member, device and exact path the source has verified.
 * A cache entry, a shared Documents directory or a document-tree URI is insufficient.
 */
internal fun interface DirectoryGrants {
    fun verified(sidecar: Sidecar): List<DirectoryGrant>
}

internal data class DirectoryGrant(val root: File, val directory: File)

/** Android currently has no member-bound picker. Keep the set empty until it has one. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DirectoryGrantModule {
    @Multibinds
    abstract fun directoryGrants(): Set<DirectoryGrants>
}

internal class WorkspaceFolders @Inject constructor(
    private val sources: Set<@JvmSuppressWildcards DirectoryGrants>,
) {
    fun available(sidecar: Sidecar): List<String> =
        sources.flatMap { source -> source.verified(sidecar) }
            .filter { accessibleDirectory(it.directory.path, listOf(it.root)) }
            .map { it.directory.path }.distinct().sorted()
}
