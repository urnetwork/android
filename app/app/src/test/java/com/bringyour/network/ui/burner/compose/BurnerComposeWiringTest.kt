package com.bringyour.network.ui.burner.compose

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Writing and sending as wired into the app, read from the sources where they
 * call the sdk, draw or navigate, which a JVM test cannot run: what each call
 * is and where it runs, that a message goes by the person's button alone,
 * that nothing of it is logged or saved, the design's copy word for word, and
 * that what the sdk does not offer has nothing to press. The rules are the
 * models' and the presentation's tests'.
 */
class BurnerComposeWiringTest {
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

        private val files: List<File>
            get() = moduleFile("src/main/java/com/bringyour/network/ui/burner/compose").listFiles()!!
                .filter { it.extension == "kt" }.sortedBy { it.name }

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }

        private fun strings(directory: String): Map<String, String> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(moduleFile("src/main/res/$directory/strings.xml")).documentElement.getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        }
    }

    @Test
    fun onlyTheViewModelsFileReachesTheSdk() {
        val reaching = files.filter { Regex("""com\.bringyour\.sdk\.\w""").containsMatchIn(it.readText()) }.map { it.name }
        assertEquals(listOf("BurnerComposeViewModel.kt"), reaching)
    }

    @Test
    fun eachCallIsTheSdksOnAWorkerThread() {
        val viewModel = source("ui/burner/compose/BurnerComposeViewModel.kt")
        for (call in listOf(
            "sdk.read(answer) { mail -> BurnerJson.book(mail.book().state()) }",
            "sdk.read(answer) { mail -> BurnerMailJson.message(mail.inbox().read(id)) }",
            "mail.checkSend(sidecarDraft(draft)) { result, error ->",
            "mail.send(sidecarDraft(draft)) { result, error ->",
            "mail.sendOnApproval(sidecarDraft(draft), mail.approvalListener(pending)) { result, error ->",
            "mail.getSendResult(Sdk.parseId(sendId)) { result, error ->",
        )) {
            assertTrue(call, viewModel.contains(call))
        }
        // neither screen listens, since the sdk reads the mail config again
        // and again for a book's listener
        assertEquals(2, Regex("""SdkBurnerMail\(sidecar, worker, listener = null\)""").findAll(viewModel).count())
        val ask = between(source("ui/burner/BurnerSdk.kt"), "fun ask(", "\n    }\n")
        assertTrue(ask.contains("worker.executeOrDrop {"))
        // with no mail there nothing is asked, and a thrown call is a refusal
        assertTrue(ask.contains("refuse(BurnerFailure(BurnerFailure.CODE_NO_MAIL, \"\"))"))
        assertTrue(ask.contains("refuse(failed(e).failure)"))
        // messages go out one after another, in the order the person sent them
        assertTrue(between(viewModel, "class BurnerSends ", "internal val model").contains("Executors.newSingleThreadExecutor"))
        assertTrue(viewModel.contains("scope.launch { host.events.collect { model.onEvent(it) } }"))
    }

    @Test
    fun nothingIsThrownBackAcrossTheBinding() {
        val viewModel = source("ui/burner/compose/BurnerComposeViewModel.kt")
        assertEquals(2, Regex("""answer\.settle\(sdk\) \{""").findAll(viewModel).count())
        val settle = between(viewModel, ".settle(sdk: SdkBurnerMail", "\n}\n")
        assertTrue(settle.contains("sdk.failed(e)"))
        assertTrue(settle.contains("runCatching { this(settled) }"))
        assertTrue(viewModel.contains("runCatching { answer(sidecarAnswerOf(result, error)) }"))
        // an answer with no list is no answer, never mail that stayed inside
        assertTrue(viewModel.contains("list == null -> BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, \"\"))"))
    }

    @Test
    fun aMessageGoesByThePersonsOneButton() {
        // the adapter asks the sdk, the app's model the adapter, the screen's
        // model the app's, and the actions the screen's
        val senders = files.filter { Regex("""\.send\(""").containsMatchIn(it.readText()) }.map { it.name }
        assertEquals(
            listOf("BurnerComposeScreen.kt", "BurnerComposeScreenModel.kt", "BurnerComposeViewModel.kt", "BurnerSendsModel.kt"),
            senders,
        )
        val screen = source("ui/burner/compose/BurnerComposeScreen.kt")
        assertEquals(1, Regex("""actions\.send\(\)""").findAll(screen).count())
        val bar = between(screen, "private fun ColumnScope.BurnerComposeBar(", "\n}\n")
        assertTrue(bar.contains("actions.send()"))
        assertTrue(bar.contains("enabled = view.canSend,"))
        // no timer sends, and no keyboard does
        for (file in files) {
            assertFalse(file.name, file.readText().contains("ImeAction.Send"))
        }
        val model = source("ui/burner/compose/BurnerSendsModel.kt")
        // one call or the other: the approval sends it only where the person asked
        assertEquals(
            listOf("if (finishOnApproval) opened.send(draft, pending, answer) else opened.send(draft, answer)"),
            model.lines().filter { it.contains("opened.send(") }.map { it.trim() },
        )
        assertFalse(model.contains("schedule(settings"))
    }

    @Test
    fun theSdkIsAskedOnlyWhileTheScreenShows() {
        val effect = between(
            source("ui/burner/compose/BurnerComposeScreen.kt"), "LifecycleStartEffect(viewModel, place) {", "\n    }\n",
        )
        assertTrue(effect.contains("viewModel.show(place)"))
        assertTrue(effect.contains("onStopOrDispose { viewModel.hide() }"))
        val show = between(source("ui/burner/compose/BurnerComposeViewModel.kt"), "internal fun show(", "\n    }\n")
        assertTrue(show.indexOf("model.setPlace(place)") < show.indexOf("model.setVisible(true)"))
    }

    @Test
    fun nothingOfAMessageIsLoggedSavedOrCopied() {
        for (file in files) {
            val text = file.readText()
            assertEquals(file.name, listOf<String>(), Regex("""Log\.\w+\(|println\(|Timber""").findAll(text).map { it.value }.toList())
            for (store in listOf(
                "SavedStateHandle", "getSharedPreferences", "openFileOutput", "DataStore", "setClipEntry", "File(", "WebView",
                "AsyncImage", "openUri", "URLConnection", "OkHttp",
            )) {
                assertFalse("${file.name} $store", text.contains(store))
            }
        }
        // what a screen keeps through a rotation is whether a part of it is
        // open and whether the keyboard came: no word of a message
        val saved = files.flatMap { Regex("""rememberSaveable[^\n]*""").findAll(it.readText()).map { match -> match.value } }
            .filter { it != "rememberSaveable" }.distinct().sorted()
        assertEquals(listOf("rememberSaveable { mutableIntStateOf(0) }", "rememberSaveable { mutableStateOf(false) }"), saved)
    }

    @Test
    fun everyScreenIsInTheGraphAndLeadsWhereItSays() {
        val graph = source("ui/burner/BurnerNavGraph.kt")
        for (way in listOf(
            "BurnerComposePlace.New(entry.toRoute<BurnerRoute.Compose>().from)",
            "BurnerComposePlace.Reply(entry.toRoute<BurnerRoute.Reply>().id)",
            "BurnerComposePlace.Forward(entry.toRoute<BurnerRoute.Forward>().id)",
            "BurnerComposePlace.Kept(entry.toRoute<BurnerRoute.Kept>().id)",
            "open = { id -> navController.navigate(BurnerRoute.Kept(id)) { launchSingleTop = true } },",
            // a second tap on its way out takes no other screen with it
            "onBack = { navController.popBackStack<T>(inclusive = true) },",
        )) {
            assertTrue(way, graph.contains(way))
        }
        // from an inbox a message goes out from it
        assertTrue(
            source("ui/burner/BurnerMailListScreen.kt")
                .contains("open(BurnerRoute.Compose(from = (ui.place as? BurnerMailPlace.Inbox)?.address.orEmpty()))"),
        )
        val home = source("ui/burner/BurnerHomeScreen.kt")
        assertTrue(home.contains("onClick = { open(BurnerRoute.Outbox) },"))
        assertTrue(home.contains("if (outbox != null) {"))
    }

    @Test
    fun whatTheSdkDoesNotOfferYetHasNothingToPress() {
        val screen = source("ui/burner/compose/BurnerComposeScreen.kt")
        assertTrue(screen.contains("BurnerComingRow(titleId = R.string.burner_compose_attachments)"))
        val coming = between(screen, "private fun BurnerComposeComing(", "\n}\n")
        assertTrue(coming.contains("R.string.coming_soon"))
        for (control in listOf("clickable", "onClick", "Button", "TextField")) {
            assertFalse(control, coming.contains(control))
        }
        // what the app alone holds, and only while it is open, says so
        assertTrue(screen.contains("R.string.burner_keeps_draft"))
        assertTrue(source("ui/burner/compose/BurnerOutboxScreen.kt").contains("R.string.burner_outbox_line"))
    }

    @Test
    fun theEnglishIsTheDesignsCopy() {
        // §18.5's Send capability, and §14.4's refusal in the sdk's words; an
        // apostrophe is written as the app's other strings write it
        val english = strings("values")
        for ((id, copy) in mapOf(
            "burner_check_too_large" to "%1\$s accepts messages only up to %2\$s from your devices, and this one is %3\$s. " +
                "Send %1\$s a smaller message; your other recipients aren't affected.",
            "burner_check_maybe_large" to "If %1\$s's mail server is an older kind, it accepts only up to %2\$s, and this message is %3\$s.",
            "burner_check_slow" to "Sending to %1\$s takes about %2\$s.",
            "burner_outcome_queued" to "Waiting for one of your computers to send it.",
            "burner_outcome_deferred" to "Sending again at %1\$s.",
            "burner_outcome_refused" to "%1\$s refused it (%2\$s).",
            "burner_outcome_refused_plain" to "%1\$s refused it.",
            "burner_outcome_tls" to "Didn't send to %1\$s: its mail server can't be authenticated, so an active URnetwork edge could read the message.",
            "burner_outcome_failed" to "Couldn't send to %1\$s.",
        )) {
            assertEquals(id, copy, english.getValue(id).replace('’', '\''))
        }
        // and each is given its parts in that order
        val lines = source("ui/burner/compose/BurnerSentLines.kt")
        assertTrue(lines.contains("leftToRight(domain),\n    burnerSizeText(cap),\n    burnerSizeText(size),"))
        assertTrue(lines.contains("leftToRight(line.domain),\n        burnerSizeText(line.cap),\n        burnerSizeText(line.size),"))
    }

    @Test
    fun noLineOfSendingNamesWhatReceives() {
        // §14.5's copy rule: an indexer, a receiver and coverage are inbound
        val english = strings("values").filterKeys { id ->
            listOf("burner_check_too", "burner_check_maybe", "burner_check_slow", "burner_outcome", "burner_waiting", "burner_outbox")
                .any { id.startsWith(it) }
        }
        assertTrue(english.isNotEmpty())
        for ((id, text) in english) {
            for (word in listOf("index", "receiv", "coverage", "always-on", "inbound")) {
                assertFalse("$id $word", text.lowercase().contains(word))
            }
        }
    }

    @Test
    fun aTimeIsThisDevicesOwnAndNotTheSdks() {
        // the sdk writes a retry's time in its own zone, which on Android is UTC
        val lines = source("ui/burner/compose/BurnerSentLines.kt")
        assertTrue(lines.contains("burnerRetryText(LocalContext.current, line.retryAtMillis)"))
        assertFalse(source("ui/burner/compose/BurnerComposeViewModel.kt").contains(".copy"))
    }

    @Test
    fun theSettingsAreTheOneSourceOfItsNumbers() {
        // QD-702: a limit, a time or a count is a field of the settings
        for (name in listOf(
            "BurnerComposeController.kt", "BurnerComposeForm.kt", "BurnerComposePresentation.kt", "BurnerComposeScreenModel.kt",
            "BurnerComposeViewModel.kt", "BurnerSendsModel.kt",
        )) {
            val numbers = Regex("""(?<![\w.%"])\d{2,}(?:_\d+)*L?(?![\w"])""")
                .findAll(source("ui/burner/compose/$name").lines().filterNot { line -> listOf("//", "/*", "*").any { line.trim().startsWith(it) } }.joinToString("\n"))
                .map { it.value }.toList()
            assertEquals(name, listOf<String>(), numbers)
        }
    }

    @Test
    fun noSourceHoldsAMarkThatTurnsTextAround() {
        // an invisible mark in a source can make code read as other code
        val marks = ('\u202a'..'\u202e') + ('\u2066'..'\u2069') + listOf('\u200b', '\u200e', '\u200f', '\ufeff')
        for (file in files) {
            assertEquals(file.name, listOf<Char>(), file.readText().filter { it in marks }.toList())
        }
    }
}
