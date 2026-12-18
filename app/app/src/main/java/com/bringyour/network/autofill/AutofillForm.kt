package com.bringyour.network.autofill

import android.text.InputType
import java.util.Locale

/** What a field of a sign-in form takes. */
enum class AutofillRole { USERNAME, PASSWORD, CODE }

/**
 * One view of the window that asked for a fill, as the parse reads it: the
 * parts of AssistStructure.ViewNode it needs and nothing of the view's text,
 * so a JVM test builds one. [K] is the platform's autofill id, which the
 * parse never looks into.
 */
data class AutofillNode<K : Any>(
    // the view's autofill id; null where it takes no fill
    val id: K? = null,
    // it takes text (View.AUTOFILL_TYPE_TEXT)
    val text: Boolean = false,
    // it is shown (View.VISIBLE)
    val visible: Boolean = true,
    val hints: List<String> = emptyList(),
    // an HTML element's tag and attributes, from a browser or WebView
    val htmlTag: String = "",
    val htmlAttributes: Map<String, String> = emptyMap(),
    // android.text.InputType's bits, 0 where none
    val inputType: Int = 0,
    // the web page's domain and scheme, as a browser or WebView reports them
    val webDomain: String? = null,
    val webScheme: String? = null,
    val children: List<AutofillNode<K>> = emptyList(),
)

/** A web origin some view of the window reported. */
data class AutofillWebOrigin(
    // lowercase, null where the view reported none (before Android 9)
    val scheme: String?,
    // as reported, lowercase
    val domain: String,
)

/** One field the fill would set. */
data class AutofillField<K : Any>(val id: K, val role: AutofillRole)

/**
 * A sign-in form: the fields a fill would set, by what each takes, and every
 * web origin the window reported. No value of any field is read.
 */
data class AutofillForm<K : Any>(
    val fields: List<AutofillField<K>>,
    val webOrigins: Set<AutofillWebOrigin>,
    // Mixed sign-in and password-change forms never qualify as a sign-up.
    val asksNewPassword: Boolean,
    val signUp: Boolean = false,
) {
    val roles: Set<AutofillRole> get() = fields.mapTo(mutableSetOf()) { it.role }
}

/** Why a window's views are not read as a form. */
enum class AutofillParseRefusal { TOO_LARGE, TOO_MANY_FIELDS }

sealed interface AutofillParse<K : Any> {
    data class Form<K : Any>(val form: AutofillForm<K>) : AutofillParse<K>

    data class Refused<K : Any>(val refusal: AutofillParseRefusal) : AutofillParse<K>
}

/**
 * The sign-in form in a window's views, from what the app or page declares
 * of each field: its autofill hints, its HTML autocomplete and type, and its
 * input type. Only a declared field is taken, with one exception: in a form
 * with a password and no declared username, the text field nearest before
 * the first password is the username, as sign-in forms lay them out. A
 * field asking for a new password is never filled. Views past the settings'
 * bound refuse the whole window rather than fill from part of it.
 */
fun <K : Any> parseAutofillForm(root: AutofillNode<K>, settings: AutofillSettings): AutofillParse<K> {
    val ordered = mutableListOf<AutofillNode<K>>()
    val origins = mutableSetOf<AutofillWebOrigin>()
    val stack = ArrayDeque<AutofillNode<K>>()
    stack.addLast(root)
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        if (settings.maxNodeCount <= ordered.size) {
            return AutofillParse.Refused(AutofillParseRefusal.TOO_LARGE)
        }
        ordered.add(node)
        node.webDomain?.takeIf { it.isNotBlank() }?.let { domain ->
            origins.add(
                AutofillWebOrigin(
                    scheme = node.webScheme?.lowercase(Locale.ROOT),
                    domain = domain.lowercase(Locale.ROOT),
                ),
            )
        }
        // children in their order, depth first
        for (child in node.children.asReversed()) {
            stack.addLast(child)
        }
    }

    val newPasswords = mutableListOf<K>()
    val seen = mutableSetOf<K>()
    // each fillable view in order, with its declared role or null
    val candidates = mutableListOf<Pair<K, AutofillRole?>>()
    for (node in ordered) {
        val id = node.id ?: continue
        if (!node.text || !node.visible || !seen.add(id)) {
            continue
        }
        when (val declared = declaredRole(node)) {
            Declared.NewPassword -> newPasswords.add(id)
            is Declared.Role -> candidates.add(id to declared.role)
            Declared.None -> candidates.add(id to null)
        }
    }

    val fields = candidates.mapNotNull { (id, role) -> role?.let { AutofillField(id, it) } }.toMutableList()
    val firstPassword = candidates.indexOfFirst { it.second == AutofillRole.PASSWORD }
    if (0 <= firstPassword && fields.none { it.role == AutofillRole.USERNAME }) {
        candidates.subList(0, firstPassword).lastOrNull { it.second == null }?.let { (id, _) ->
            fields.add(fields.indexOfFirst { it.role == AutofillRole.PASSWORD }, AutofillField(id, AutofillRole.USERNAME))
        }
    }
    val signUp = newPasswords.isNotEmpty() && fields.singleOrNull()?.role == AutofillRole.USERNAME
    if (signUp) {
        newPasswords.forEach { id -> fields.add(AutofillField(id, AutofillRole.PASSWORD)) }
    }
    if (settings.maxFieldCount < fields.size) {
        return AutofillParse.Refused(AutofillParseRefusal.TOO_MANY_FIELDS)
    }
    return AutofillParse.Form(AutofillForm(fields, origins, newPasswords.isNotEmpty(), signUp))
}

private sealed interface Declared {
    data class Role(val role: AutofillRole) : Declared

    data object NewPassword : Declared

    data object None : Declared
}

// What a view says it takes: its hints first, then its HTML, then its input type.
private fun declaredRole(node: AutofillNode<*>): Declared {
    val hints = node.hints.map { it.lowercase(Locale.ROOT) }
    when {
        hints.any { it in NEW_PASSWORD_HINTS } -> return Declared.NewPassword
        hints.any { it in PASSWORD_HINTS } -> return Declared.Role(AutofillRole.PASSWORD)
        hints.any { it in CODE_HINTS } -> return Declared.Role(AutofillRole.CODE)
        hints.any { it in USERNAME_HINTS } -> return Declared.Role(AutofillRole.USERNAME)
    }
    if (node.htmlTag.equals(HTML_INPUT, ignoreCase = true)) {
        val attributes = node.htmlAttributes.mapKeys { it.key.lowercase(Locale.ROOT) }
        val autocomplete = attributes[HTML_AUTOCOMPLETE].orEmpty().lowercase(Locale.ROOT)
            .split(' ', '\t', '\n').filter { it.isNotEmpty() }
        val type = attributes[HTML_TYPE].orEmpty().lowercase(Locale.ROOT)
        when {
            HTML_NEW_PASSWORD in autocomplete -> return Declared.NewPassword
            HTML_CURRENT_PASSWORD in autocomplete -> return Declared.Role(AutofillRole.PASSWORD)
            HTML_ONE_TIME_CODE in autocomplete -> return Declared.Role(AutofillRole.CODE)
            HTML_USERNAME in autocomplete || HTML_EMAIL in autocomplete -> return Declared.Role(AutofillRole.USERNAME)
            type == HTML_TYPE_PASSWORD -> return Declared.Role(AutofillRole.PASSWORD)
            type == HTML_TYPE_EMAIL -> return Declared.Role(AutofillRole.USERNAME)
        }
    }
    val inputClass = node.inputType and InputType.TYPE_MASK_CLASS
    val variation = node.inputType and InputType.TYPE_MASK_VARIATION
    if (inputClass == InputType.TYPE_CLASS_TEXT) {
        when (variation) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> return Declared.Role(AutofillRole.PASSWORD)
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> return Declared.Role(AutofillRole.USERNAME)
        }
    }
    return Declared.None
}

// View.AUTOFILL_HINT_* and androidx.autofill's HintConstants, lowercased,
// with the HTML autocomplete words some pages put in a hint
private val USERNAME_HINTS = setOf("username", "emailaddress", "email")
private val PASSWORD_HINTS = setOf("password", "current-password")
private val NEW_PASSWORD_HINTS = setOf("newpassword", "new-password")
private val CODE_HINTS = setOf("smsotpcode", "2faappotpcode", "emailotpcode", "one-time-code")

private const val HTML_INPUT = "input"
private const val HTML_AUTOCOMPLETE = "autocomplete"
private const val HTML_TYPE = "type"
private const val HTML_TYPE_PASSWORD = "password"
private const val HTML_TYPE_EMAIL = "email"
private const val HTML_USERNAME = "username"
private const val HTML_EMAIL = "email"
private const val HTML_CURRENT_PASSWORD = "current-password"
private const val HTML_NEW_PASSWORD = "new-password"
private const val HTML_ONE_TIME_CODE = "one-time-code"
