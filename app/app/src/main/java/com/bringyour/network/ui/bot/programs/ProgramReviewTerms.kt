package com.bringyour.network.ui.bot.programs

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Only the resolved native entry or the reviewed agent card supplies this row. */
internal data class ProgramReviewer(
    val choice: String,
    val model: String?,
    val label: String?,
    val price: Long,
    val disclosure: String?,
    val version: Long?,
    val sameFamily: Boolean,
) {
    val key get() = if (choice == "named") requireNotNull(model) else choice
    val hold get() = 2L * price
    val fallback get() = choice == "auto" && sameFamily

    companion object {
        fun read(raw: JsonObject): ProgramReviewer {
            val choice = requireNotNull(raw.exact("choice"))
            if (choice == "none") {
                require(raw.keys == setOf("choice"))
                return ProgramReviewer(choice, null, null, 0, null, null, false)
            }
            require(choice == "auto" || choice == "named")
            val label = requireNotNull(raw.exact("label"))
            require(label in setOf("local", "AP", "A1", "A2", "none"))
            val model = requireNotNull(raw.exact("model"))
            require(model !in setOf("none", "auto") && model.none(Char::isWhitespace))
            val amount = if ("worst_case_nano_usd" in raw) requireNotNull(raw.number("worst_case_nano_usd")) else 0L
            require(amount in 0..Long.MAX_VALUE / 2)
            val disclosure = raw.exact("disclosure_id")
            val version = raw.number("disclosure_version")
            if (label == "none") {
                require(disclosure != null && disclosure.startsWith("inference:") && disclosure.length > "inference:".length)
                require(version != null && version in 1..UInt.MAX_VALUE.toLong())
            } else {
                require("disclosure_id" !in raw && "disclosure_version" !in raw)
            }
            val same = if ("same_family" in raw) requireNotNull(raw.flag("same_family")) else false
            require(raw.keys.all { it in setOf(
                "choice", "label", "model", "worst_case_nano_usd", "disclosure_id", "disclosure_version", "same_family",
            ) })
            return ProgramReviewer(choice, model, label, amount, disclosure, version, same)
        }
    }
}

/** A choice can be shown only from a verified estimate, never from the person's input. */
internal data class ProgramTimingOffer(val seconds: Long, val saving: Long) {
    companion object {
        fun read(body: JsonObject): ProgramTimingOffer? {
            if ("timing_offer" !in body) return null
            val raw = body.getValue("timing_offer") as JsonObject
            require(raw.keys == setOf("window_seconds", "saving_nano_usd"))
            val window = requireNotNull(raw.number("window_seconds"))
            val saving = requireNotNull(raw.number("saving_nano_usd"))
            require(window > 0 && saving > 0)
            return ProgramTimingOffer(window, saving)
        }
    }
}

/** Reject proposed and reviewed modes that differ, missing reviewers and an unpayable second hold. */
internal fun checkProgramTerms(options: JsonObject, body: JsonObject, approval: JsonObject, schedule: JsonObject) {
    val selected = options.flag("cheapest_by") == true
    require(("cheapest_by" in options) == selected)
    require(("cheapest_by" in schedule) == selected && (schedule.flag("cheapest_by") == true) == selected)
    val offer = ProgramTimingOffer.read(body)
    if (selected) require(offer != null)
    var room = minOf(
        requireNotNull((approval.getValue("run_budget") as JsonObject).number("amount")),
        requireNotNull((approval.getValue("month_budget") as JsonObject).number("amount")),
    )
    require(room > 0)
    val names = mutableSetOf<String>()
    val agents = approval.getValue("agents") as JsonArray
    require(agents.isNotEmpty())
    agents.forEach { value ->
        val agent = value as JsonObject
        require(names.add(requireNotNull(agent.exact("name"))))
        val reviewer = ProgramReviewer.read(agent.getValue("reviewer") as JsonObject)
        require(reviewer.hold <= room)
        room -= reviewer.hold
    }
}

/** Keep the exact draft except for timing. A new request still needs its own review and save. */
internal fun programTimingDraft(options: JsonObject, body: JsonObject, wait: Boolean): JsonObject? {
    if ((options.flag("cheapest_by") == true) == wait || wait && ProgramTimingOffer.read(body) == null) return null
    return if (wait) JsonObject(options + ("cheapest_by" to JsonPrimitive(true))) else JsonObject(options - "cheapest_by")
}
