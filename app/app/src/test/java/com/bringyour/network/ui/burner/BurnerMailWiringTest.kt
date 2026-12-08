package com.bringyour.network.ui.burner

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mail screens as wired into the app (B3, B4, B12, B20), read from the
 * sources where they call the sdk, draw or navigate, which a JVM test cannot
 * run: what each call is, that nothing is fetched or opened without the
 * person, where each tap leads, that the panes are outside the NavHost, and
 * that what the sdk does not offer has nothing to press. The rules are the
 * models' and the presentations' tests'.
 */
class BurnerMailWiringTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.exists() }
            assertNotNull("$path not found", file)
            return file!!
        }

        private fun source(path: String) = moduleFile("src/main/java/com/bringyour/network/$path").readText()

        private val burnerFiles: List<File>
            get() = moduleFile("src/main/java/com/bringyour/network/ui/burner").listFiles()!!
                .filter { it.extension == "kt" }.sortedBy { it.name }

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    @Test
    fun eachCallIsTheSdksOwn() {
        val viewModels = source("ui/burner/BurnerMailViewModels.kt")
        for (call in listOf(
            "sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }",
            "sdk.read(answer) { mail -> BurnerJson.unread(mail.inbox().state()) }",
            "sdk.read(answer) { mail -> BurnerMailJson.page(mail.inbox().list(BurnerMailJson.listRequest(request))) }",
            "sdk.read(answer) { mail -> BurnerMailJson.message(mail.inbox().read(id)) }",
            "sdk.act(answer) { mail -> mail.inbox().flag(BurnerMailJson.flagRequest(id, flags)) }",
        )) {
            assertTrue(call, viewModels.contains(call))
        }
        // a message is changed by the changes alone, on one thread, so the
        // changes happen in the order the person made them
        assertEquals(1, Regex("""\.flag\(""").findAll(viewModels).count())
        assertTrue(between(viewModels, "class BurnerChanges ", "internal val model").contains("Executors.newSingleThreadExecutor"))
        assertTrue(viewModels.contains("openController = { sidecar -> SdkBurnerChangesController(sidecar, worker) }"))
        // they listen for nothing, and a message for the inbox alone, since
        // the sdk reads the mail config again and again for a book's listener
        assertTrue(viewModels.contains("SdkBurnerMail(sidecar, worker, listener = null)"))
        val message = between(viewModels, "class BurnerMessageViewModel ", "init {")
        assertTrue(message.contains("hears = setOf(BurnerHears.INBOX)"))
        val list = between(viewModels, "class BurnerMailListViewModel ", "init {")
        assertTrue(list.contains("hears = BurnerHears.entries.toSet()"))
    }

    @Test
    fun theSdkIsReadOnlyWhileAListOrAMessageShows() {
        val list = between(source("ui/burner/BurnerMailListScreen.kt"), "LifecycleStartEffect(viewModel, place) {", "\n    }\n")
        assertTrue(list.contains("viewModel.show(place)"))
        assertTrue(list.contains("onStopOrDispose { viewModel.hide() }"))
        val message = between(source("ui/burner/BurnerMessageScreen.kt"), "LifecycleStartEffect(viewModel, id) {", "\n    }\n")
        assertTrue(message.contains("viewModel.show(id)"))
        assertTrue(message.contains("onStopOrDispose { viewModel.hide() }"))
        // a list knows which it is before it reads
        val show = between(source("ui/burner/BurnerMailViewModels.kt"), "internal fun show(place: BurnerMailPlace) {", "\n    }\n")
        assertTrue(show.indexOf("model.setPlace(place)") < show.indexOf("model.setVisible(true)"))
    }

    @Test
    fun aMessageIsTextAloneAndNothingInItIsFetched() {
        val message = source("ui/burner/BurnerMessageScreen.kt")
        // Q-UI-21: nothing that loads a picture or a page is anywhere here
        for (file in burnerFiles) {
            for (loader in listOf("WebView", "AsyncImage", "coil", "Glide", "Picasso", "URLConnection", "OkHttp", "Html.fromHtml", "fromHtml", "BitmapFactory", "toBitmap")) {
                assertFalse("${file.name} $loader", file.readText().contains(loader))
            }
        }
        assertTrue(message.contains("stringResource(id = R.string.burner_text_only)"))
    }

    @Test
    fun aLinkOpensOnlyOnceThePersonSawItWholeAndSaidSo() {
        val message = source("ui/burner/BurnerMessageScreen.kt")
        // the one place that opens an address, in the dialog's own button
        assertEquals(
            listOf("BurnerMessageScreen.kt"),
            burnerFiles.filter { it.readText().contains("openUri(") || it.readText().contains("ACTION_VIEW") }.map { it.name },
        )
        val dialog = between(message, "private fun BurnerLinkDialog(", "\n}\n")
        assertEquals(1, Regex("""openUri\(""").findAll(message).count())
        assertTrue(between(dialog, "confirmButton = {", "dismissButton").contains("uriHandler.openUri(link.url)"))
        for (shown in listOf("link.host,", "Text(link.url,")) {
            assertTrue(shown, dialog.contains(shown))
        }
        // a tap on the text only asks
        assertTrue(message.contains("burnerLinkedText(view) { asked = it }"))
        assertTrue(message.contains("LinkAnnotation.Clickable("))
        assertFalse(message.contains("LinkAnnotation.Url("))
    }

    @Test
    fun theNameASenderGivesStandsBesideItsAddress() {
        val from = between(source("ui/burner/BurnerMessageScreen.kt"), "private fun BurnerMessageFrom(", "\n}\n")
        assertTrue(from.indexOf("view.sender.shown") < from.indexOf("view.sender.address,"))
        assertTrue(from.contains("stringResource(id = R.string.burner_to, leftToRight(view.address))"))
    }

    @Test
    fun eachTapLeadsWhereItSays() {
        val list = source("ui/burner/BurnerMailListScreen.kt")
        for (way in listOf(
            "onClick = { open(BurnerRoute.Message(row.id)) }",
            "BurnerMailPlace.AllInboxes -> BurnerRoute.Search()",
            "is BurnerMailPlace.Inbox -> BurnerRoute.Search(address = place.address, groupRepoId = place.groupRepoId)",
            "is BurnerMailPlace.Category -> BurnerRoute.Search(category = place.label)",
            "open(BurnerRoute.Compose(from = (ui.place as? BurnerMailPlace.Inbox)?.address.orEmpty()))",
            "openTrash = { actions.setFolder(BurnerFolder.TRASH) }",
        )) {
            assertTrue(way, list.contains(way))
        }
        val message = source("ui/burner/BurnerMessageScreen.kt")
        for (way in listOf(
            "reply = { open(BurnerRoute.Reply(id)) }",
            "forward = { open(BurnerRoute.Forward(id)) }",
            "openCategory = { label -> open(BurnerRoute.Category(label)) }",
            // an act that is done with the message goes back
            "else -> if (actions.act(act)) onBack()",
        )) {
            assertTrue(way, message.contains(way))
        }
        val graph = source("ui/burner/BurnerNavGraph.kt")
        assertTrue(graph.contains("BurnerMailPlace.Inbox(route.address, route.fromGroup, route.groupRepoId)"))
        assertTrue(graph.contains("groupRepoId = place.groupRepoId,"))
        assertTrue(graph.contains("onBack = { navController.popBackStack<BurnerRoute.Message>(inclusive = true) }"))
        assertTrue(graph.contains("show = { next -> navController.openFromBurnerList(BurnerRoute.Message(next)) }"))
        // a message takes the place of the one that is open
        val panes = source("ui/burner/BurnerPanes.kt")
        assertTrue(panes.contains("BurnerMailPlace.Inbox(it.address, it.fromGroup, it.groupRepoId)"))
        val open = between(panes, "internal fun NavController.openFromBurnerList(", "\n}\n")
        assertTrue(open.contains("popUpTo<BurnerRoute.Message> { inclusive = true }"))
        assertTrue(graph.contains("onBack = { navController.closeBurnerList(place) }"))
        assertTrue(panes.contains("{ navController.closeBurnerList(place) }"))
        val close = between(panes, "internal fun NavController.closeBurnerList(", "\n}\n")
        assertTrue(close.contains("popBackStack<BurnerRoute.CategoryInbox>(inclusive = true)"))
        assertTrue(close.contains("place is BurnerMailPlace.Inbox && place.fromGroup -> popBackStack<BurnerRoute.Inbox>(inclusive = true)"))
    }

    @Test
    fun thePanesStandBesideTheNavHostAndDrawEachScreenOnce() {
        val host = source("ui/MainNavHost.kt")
        val row = between(host, "BurnerStartPanes(\n", "startDestination = Route.ConnectContainer,")
        assertTrue(row.contains("NavHost("))
        val graph = source("ui/burner/BurnerNavGraph.kt")
        val home = between(graph, "composable<Route.BurnerHome> {", "\n    }\n")
        assertTrue(home.contains("if (1 < rememberBurnerPanes(navController).count) {\n            BurnerPanePlaceholder()"))
        val list = between(graph, "private fun BurnerMailListPlace(", "\n}\n")
        assertTrue(list.contains("if (BurnerPane.LIST in rememberBurnerPanes(navController).start) {\n        BurnerPanePlaceholder()"))
        // what a pane holds is its place's in the back stack: the home's view model and the list's, whose
        // type the list names since its Mail tools action reads it too
        val panes = source("ui/burner/BurnerPanes.kt")
        assertEquals(2, Regex("""viewModel = rememberEntryViewModel(<\w+>)?\(entry\)""").findAll(panes).count())
    }

    @Test
    fun theNoticeOfAChangeShowsInOnePlace() {
        // beside its list a message leaves the notice to it
        assertTrue(
            source("ui/burner/BurnerMessageScreen.kt")
                .contains("notice = if (besideList) null else viewModel.changes.ui.notice"),
        )
        assertTrue(source("ui/burner/BurnerNavGraph.kt").contains("besideList = BurnerPane.LIST in rememberBurnerPanes(navController).start"))
    }

    @Test
    fun whatTheSdkDoesNotOfferYetIsALineWithNothingToPress() {
        val list = source("ui/burner/BurnerMailListScreen.kt")
        for (id in listOf("burner_spam_model", "burner_spam_reports")) {
            assertTrue(id, list.contains("BurnerComingRow(titleId = R.string.$id)"))
        }
        // an attachment is named, and nothing opens it (AN-62)
        val attachments = between(source("ui/burner/BurnerMessageScreen.kt"), "private fun BurnerAttachments(", "\n}\n")
        for (control in listOf("clickable", "onClick", "Button")) {
            assertFalse(control, attachments.contains(control))
        }
        assertTrue(attachments.contains("R.string.burner_attachments_coming"))
    }

    @Test
    fun noSourceHoldsAMarkThatTurnsTextAround() {
        // an invisible mark in a source can make code read as other code
        val marks = ('\u202a'..'\u202e') + ('\u2066'..'\u2069') + listOf('\u200b', '\u200e', '\u200f', '\ufeff')
        for (file in burnerFiles) {
            assertEquals(file.name, listOf<Char>(), file.readText().filter { it in marks }.toList())
        }
    }
}
