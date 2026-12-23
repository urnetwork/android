package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the app writes to the device's log about its links, read from its
 * sources. A sign-in returns by a link that has the identity token, the
 * sign-in code or the wallet's signature in its query, so a log line that has
 * the link, or a value out of it, gives the sign-in to whoever reads the log.
 * Any ur:// link opens the app too, whatever its host and path name. A line
 * may name the step and the link's scheme, no more, and a line of any other
 * screen or service no Intent, Uri or extras whole.
 */
class SignInLogTest {
    private val sources = listOf("", "app/", "app/app/").map { File(it + "src") }.first { File(it, "main/java").isDirectory }

    private fun source(path: String): String {
        val file = File(sources, path)
        assertTrue("$path not found", file.isFile)
        return file.readText()
    }

    // every source that a release has: not a test's, nor the debug build's own
    private fun released(): List<File> = sources.listFiles()!!
        .filter { !it.name.startsWith("test") && !it.name.startsWith("androidTest") && it.name != "acceptanceShared" && it.name != "debug" }
        .flatMap { folder -> folder.walk().filter { it.extension == "kt" || it.extension == "java" } }
        .sortedBy { it.path }

    // where the bracket that opens at [open] closes, strings and comments aside
    private fun closing(code: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < code.length) {
            when {
                code.startsWith("//", i) -> i = code.indexOf('\n', i)
                code.startsWith("/*", i) -> i = code.indexOf("*/", i) + 1
                code[i] == '"' -> i = stringEnd(code, i)
                code[i] in "({[" -> depth++
                code[i] in ")}]" -> if (--depth == 0) return i
            }
            i++
        }
        throw AssertionError("nothing closes the bracket at $open")
    }

    // the last quote of the string that starts at [start]
    private fun stringEnd(code: String, start: Int): Int {
        if (code.startsWith("\"\"\"", start)) return code.indexOf("\"\"\"", start + 3) + 2
        var i = start + 1
        while (code[i] != '"') {
            when {
                code[i] == '\\' -> i++
                code.startsWith("\${", i) -> i = closing(code, i + 1)
            }
            i++
        }
        return i
    }

    // a call's text without what it says outright: its code, and what its strings take in
    private fun values(call: String): String {
        val values = StringBuilder()
        var i = 0
        while (i < call.length) {
            if (call[i] != '"') {
                values.append(call[i++])
                continue
            }
            val end = stringEnd(call, i)
            Regex("""\$\{|\$(\w+)""").let { template ->
                var at = i + 1
                while (true) {
                    val match = template.find(call.substring(0, end), at) ?: break
                    val to = if (match.value == "\${") closing(call, match.range.last) else match.range.last
                    values.append(' ').append(call, match.range.first + 1, to + 1).append(' ')
                    at = to + 1
                }
            }
            i = end + 1
        }
        return values.toString()
    }

    // the functions of a source, each with its parameters and its body
    private fun functions(code: String): Sequence<String> =
        Regex("""\bfun (?:<[^>]*> )?(?:\w+\.)?\w+\(""").findAll(code).map { match ->
            val parameters = closing(code, match.range.last)
            val body = code.indexOf('{', parameters)
            code.substring(match.range.first, if (body < 0) parameters + 1 else closing(code, body) + 1)
        }

    private fun names(code: String, name: String) = Regex("""(?<![\w.])${Regex.escape(name)}\b(?!\s*=[^=])""").containsMatchIn(code)

    // the names in a function that are a link, and those that are a value out of one
    private fun linked(function: String): Pair<Set<String>, Set<String>> {
        val links = (Regex("""\b(\w+): (?:android\.net\.)?Uri\b""").findAll(function).map { it.groupValues[1] } +
            Regex("""\.data\b[^\n]*\?\.let \{ (\w+) ->""").findAll(function).map { it.groupValues[1] } +
            listOf("intent", "data")).toMutableSet()
        val values = mutableSetOf<String>()
        for (match in Regex("""\bval (\w+)(?:: [\w.?<>]+)? = """).findAll(function)) {
            // to the end of the statement: the first line end that is in no bracket
            var end = match.range.last + 1
            while (end < function.length && function[end] != '\n') {
                end = if (function[end] == '"') stringEnd(function, end) else if (function[end] in "({[") closing(function, end) else end
                end++
            }
            val initial = values(function.substring(match.range.last + 1, minOf(end, function.length)))
            val name = match.groupValues[1]
            if (Regex("""Uri(\(|\.parse)""").containsMatchIn(initial) && links.none { names(initial, it) } || name.endsWith("Uri")) {
                links += name
            } else if ("QueryParameter" in initial || "queryParameters" in initial || links.any { names(initial, it) } || values.any { names(initial, it) }) {
                values += name
            }
        }
        return links to values
    }

    // the log calls of a source that have a link, or a value out of one
    private fun leaks(code: String): List<String> = functions(code).flatMap { function ->
        val (links, values) = linked(function)
        Regex("""\bLog\.\w+\(""").findAll(function).mapNotNull { match ->
            val call = function.substring(match.range.first, closing(function, match.range.last) + 1)
            // what may be said of a link, and of the sign-in that it returns to: its scheme,
            // a wallet's error number, and whether it had a value
            val said = values(call.substringAfter('('))
                .replace(Regex("""\b\w+\??\.(scheme|authJwtType)\b|\berrorCode\b|\b\w+(\.\w+)? != null\b"""), "")
            // an answer of the api prints every field it has, its jwt too
            val named = (links + values).firstOrNull { Regex("""(?<![\w.])$it\b""").containsMatchIn(said) }
                ?: Regex("""(?<![\w.])result\b(?!\?*\.error\b)""").find(said)?.value
            if (named == null && "QueryParameter" !in said && "fragment" !in said) null else "$named: $call"
        }
    }.distinct().toList()

    // the log calls of any source that have an Intent, a Uri or its extras whole
    private fun wholes(code: String): List<String> {
        if ("Log." !in code) return emptyList()
        val named = Regex("""\b(\w+): (?:android\.(?:net|content)\.)?(?:Uri|Intent|Bundle)\b""").findAll(code).map { it.groupValues[1] }.toSet() +
            setOf("intent", "extras", "uri", "url", "link")
        return Regex("""\bLog\.\w+\(""").findAll(code).mapNotNull { match ->
            val call = code.substring(match.range.first, closing(code, match.range.last) + 1)
            val said = values(call.substringAfter('(')).replace(Regex("""\b\w+\??\.(scheme|action)\b"""), "")
            val name = named.firstOrNull { Regex("""(?<![\w.])$it\b""").containsMatchIn(said) }
                ?: Regex("""\.(extras|data|dataString|toUri)\b|get\w*Extra\(""").find(said)?.value
            name?.let { "$it: $call" }
        }.toList()
    }

    @Test
    fun noScreenThatReceivesLinksLogsOneOrAValueOutOfIt() {
        val found = listOf("google", "ungoogle", "solana_dapp", "ethos_dapp").flatMap { flavor ->
            listOf("LoginActivity.kt", "MainActivity.kt").flatMap { screen ->
                val code = source("$flavor/java/com/bringyour/network/$screen")
                assertTrue("$flavor $screen has log lines", "Log." in code)
                leaks(code).map { "$flavor $screen $it" }
            }
        }
        assertEquals("", found.joinToString("\n"))
    }

    @Test
    fun theCheckSeesEachWayALinkGetsIntoALine() {
        fun found(body: String) = leaks("fun returned(uri: Uri) {\n$body\n}")
        for (line in listOf(
            "Log.i(TAG, \"return \$uri\")",
            "Log.i(TAG, \"return \" + uri)",
            "Log.i(TAG, \"return \${uri.query}\")",
            "Log.i(TAG, \"return \${uri.scheme}://\${uri.host}\")",
            "Log.i(TAG, \"return \${uri.path}\")",
            "Log.i(TAG, \"return \${uri.toString()}\")",
            "Log.i(TAG, \"return\", IllegalStateException(\"\$uri\"))",
            "val token = uri.getQueryParameter(\"id_token\")\nLog.i(TAG, \"return \$token\")",
            "val token = uri.getQueryParameter(\"id_token\")\nval claims = claimsOf(token)\nLog.i(\n    TAG,\n    \"return \$claims\",\n)",
            "val outcome = outcomeOf(attempts, returnOf(uri)) { it }\nLog.i(TAG, \"error: \${outcome.error}\")",
            "val bridgeUri = when (action) {\n    else -> uri\n}\nLog.i(TAG, \"return \$bridgeUri\")",
            "intent?.data?.let { u ->\n    Log.i(TAG, \"return \$u\")\n}",
            "api.authCodeLogin(args) { result, err -> Log.i(TAG, \"result is: \$result\") }",
        )) assertEquals(line, 1, found(line).size)
        for (line in listOf(
            "Log.i(TAG, \"return\")",
            "Log.i(TAG, \"return \${uri.scheme}\")",
            "val error = uri.getQueryParameter(\"error\")\nLog.i(TAG, \"refused, error named: \${error != null}\")",
            "val errorCode = uri.getQueryParameter(\"errorCode\")\nLog.i(TAG, \"refused: code=\$errorCode\")",
            "val token = uri.getQueryParameter(\"id_token\")\nLog.i(TAG, \"a return with a token\")",
            "api.authCodeLogin(args) { result, err -> Log.i(TAG, \"refused: \${result?.error?.code}\") }",
        )) assertEquals(line, emptyList<String>(), found(line))
    }

    @Test
    fun noOtherSourceLogsAnIntentALinkOrItsExtrasWhole() {
        val files = released()
        assertTrue("${files.size} sources", 100 < files.size)
        val found = files.flatMap { file -> wholes(file.readText()).map { "${file.relativeTo(sources)} $it" } }
        assertEquals("", found.joinToString("\n"))
    }

    @Test
    fun theWiderCheckSeesAWholeIntentAndPassesItsAction() {
        for (line in listOf(
            "Log.i(TAG, \"start \$intent\")",
            "Log.i(TAG, \"start \" + intent.extras)",
            "Log.i(TAG, \"start \${intent.getStringExtra(NAME)}\")",
            "Log.i(TAG, \"start \${start?.data}\")",
            "fun open(page: Uri) {\n    Log.i(TAG, \"open \$page\")\n}",
        )) assertEquals(line, 1, wholes(line).size)
        for (line in listOf("Log.i(TAG, \"start \${intent.action}\")", "Log.i(TAG, \"start\", e)")) {
            assertEquals(line, emptyList<String>(), wholes(line))
        }
    }

    // the words of a refused return come out of its link, and a json error quotes
    // the text it could not read: here a wallet's signature
    @Test
    fun aRefusedReturnAndAnUnreadBundleSayNothingOfWhatTheyHad() {
        val utils = source("main/java/com/bringyour/network/ui/login/LoginUtils.kt")
        val finish = functions(utils.substring(utils.indexOf("fun finishBrowserSignIn("))).first { it.startsWith("fun finishBrowserSignIn(") }
        val lines = Regex("""(?<![\w.])log\(""").findAll(finish).map { finish.substring(it.range.first, closing(finish, it.range.last) + 1) }.toList()
        assertTrue("${lines.size} lines", lines.size == 2)
        for (line in lines) assertFalse(line, Regex("""\b(message|returnUrl|idToken|e)\b""").containsMatchIn(values(line)))

        val bundle = source("main/java/com/bringyour/network/ui/login/WalletCreateBundle.kt")
        val calls = Regex("""\bLog\.\w+\(""").findAll(bundle).map { bundle.substring(it.range.first, closing(bundle, it.range.last) + 1) }.toList()
        assertTrue("${calls.size} lines", calls.isNotEmpty())
        for (call in calls) assertFalse(call, Regex("""\b(e|this|json|jsonBytes)\b(?!\.javaClass)""").containsMatchIn(values(call.substringAfter('('))))
    }

    // what the system says of a link that it could not open names the link
    @Test
    fun aLinkThatDidNotOpenIsLoggedByTheExceptionsKind() {
        val opens = Regex("""\blaunchUrl\(|\bopenUri\(|\bstartActivity\(Intent\(Intent\.ACTION_VIEW""")
        val lines = released().flatMap { file ->
            val code = file.readText()
            opens.findAll(code).mapNotNull { open ->
                val log = Regex("""\bLog\.\w+\(""").find(code, open.range.last)?.takeIf { it.range.first < open.range.last + 300 }
                log?.let { file.name to code.substring(it.range.first, closing(code, it.range.last) + 1) }
            }
        }.distinct()
        assertTrue("$lines", 4 <= lines.size)
        for ((file, line) in lines) {
            assertFalse("$file $line", Regex("""\bmessage\b|\b(e|it|error)\b(?!\.javaClass)""").containsMatchIn(values(line.substringAfter('('))))
        }
    }

    // a web view writes its pages' console messages to the log, with their addresses,
    // unless its chrome client takes them: the pay page's has the payment's secret
    @Test
    fun everyWebViewKeepsItsPagesConsoleToItself() {
        val views = released().filter { Regex("""(?<![\w.])WebView\(""").containsMatchIn(it.readText()) }
        assertEquals(listOf("PayPageWebView.kt"), views.map { it.name })
        for (view in views) {
            val code = view.readText()
            assertTrue(view.name, "private open class QuietChromeClient : WebChromeClient() {\n        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true\n" in code)
            assertEquals(
                view.name,
                Regex("""(?<![\w.])WebView\(""").findAll(code).count(),
                Regex("""ebChromeClient = object : QuietChromeClient\(\)""").findAll(code).count(),
            )
        }
    }
}
