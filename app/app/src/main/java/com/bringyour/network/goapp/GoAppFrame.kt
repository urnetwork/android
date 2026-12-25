package com.bringyour.network.goapp

/** What a web engine's process and the app send each other (AppProcessSocket). */
internal object GoAppFrame {
    /** To the engine, first and once: the page to load. */
    const val PAGE = 1

    /** Both ways: one message of the page (sdk goapp/message.mjs). */
    const val MESSAGE = 2

    /** From the engine, last: why it ended, a word of [GoAppEngineEnd]. */
    const val ENDED = 3
}

/** Why an engine ended by itself. The words are the sdk's (GoAppEngineListener.ended). */
internal object GoAppEngineEnd {
    /** The app closed it. */
    const val CLOSED = "closed"

    /** Its process ended: out of memory, a crash, or a stop that nothing else reached. */
    const val LOST = "lost"

    /** The phone's web view is missing or older than Go apps need. */
    const val UNSUPPORTED = "unsupported"
}
