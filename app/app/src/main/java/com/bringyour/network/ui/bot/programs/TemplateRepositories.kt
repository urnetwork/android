package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.of
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarTemplateForm

/** The person's own repositories that a template can go into, by name (sdk, sidecar_template_own_repositories.go). */
@Immutable
internal data class TemplateRepositories(
    val read: PageRead = PageRead(KitShown(KitBody.Skeleton)),
    val rows: List<TemplateOwnRepository> = emptyList(),
)

/** One of them. [key] is what the controller takes and nothing shows; [name] is somebody's words, never "". */
@Immutable
internal data class TemplateOwnRepository(val key: String, val name: String)

internal fun templateRepositories(form: SidecarTemplateForm) = TemplateRepositories(
    read = form.repositoriesRead?.toPage() ?: PageRead(KitShown(KitBody.Skeleton)),
    rows = form.repositories?.let { list -> sdkValues(list.len(), list::get) { TemplateOwnRepository(it.key, it.name) } }.orEmpty(),
)

/** Under the field for one on a git host: the one of their own that was picked, or the way to pick one. */
@Composable
internal fun OwnRepositoryRow(pickedName: String, onOpen: () -> Unit) {
    KitGroup(Modifier.padding(top = KitSpace.s)) {
        KitRow(
            title = if (pickedName.isEmpty()) stringResource(R.string.templates_repository_pick) else untrusted(pickedName),
            end = KitEnd.Go(),
            onClick = onOpen,
        )
    }
}

/** The list to pick from, by name. */
@Composable
internal fun OwnRepositorySheet(
    repositories: TemplateRepositories,
    pickedName: String,
    host: SidecarHostState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val shown = repositories.read.shown
    val words = pageWords(
        read = repositories.read,
        host = host,
        empty = stringResource(R.string.templates_repository_pick_none),
        failed = stringResource(R.string.storage_repositories_failed),
    )
    KitSheet(title = stringResource(R.string.templates_repository_pick), onDismiss = onDismiss) {
        val stale = words.stale.takeIf { shown.stale != KitStale.None && shown.body != KitBody.Failed }
        if (stale != null) KitStaleLine(stale, onRetry = onRetry.takeIf { shown.retry })
        when (shown.body) {
            KitBody.Skeleton -> KitSkeleton(count = 3, lines = 1)
            KitBody.Content -> KitGroup {
                repositories.rows.forEach { row ->
                    KitRow(
                        title = untrusted(row.name),
                        end = KitEnd.Choice(row.name == pickedName),
                        onClick = {
                            onPick(row.key)
                            onDismiss()
                        },
                    )
                }
            }
            // nothing was there when it was read last, and whether something is now isn't known
            KitBody.Empty -> if (stale == null) KitMessage(words.empty)
            else -> KitMessage(
                words.of(shown.body).orEmpty(),
                action = if (shown.retry) KitAction(stringResource(R.string.retry), onClick = onRetry) else null,
            )
        }
    }
}
