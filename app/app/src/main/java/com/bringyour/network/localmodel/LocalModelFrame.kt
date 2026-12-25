package com.bringyour.network.localmodel

import com.bringyour.network.AppProcessPipe

/** What the app and the process of a model on the phone send each other, one model a socket. The texts are the sdk's. */
internal object LocalModelFrame {
    /** To the engine, first and once: the path of the model's file, then the settings of its load, which starts it. */
    const val PATH = 1
    const val LOAD = 2

    /** From the engine, once: the model is loaded, or why not. */
    const val LOADED = 3
    const val REFUSED = 4

    /** To the engine: a request to answer after the one before, and to stop the one that runs. */
    const val GENERATE = 5
    const val CANCEL = 6

    /** From the engine: one event of the answer, and that the call is over, with why it couldn't run or nothing. */
    const val EVENT = 7
    const val DONE = 8
}

/** Opens the way to one model's engine: what it sends, in order on a thread of its own, and then once that it's gone. */
internal typealias LocalModelConnect = (received: (kind: Int, bytes: ByteArray) -> Unit, ended: () -> Unit) -> AppProcessPipe

internal fun AppProcessPipe.send(kind: Int, text: String = "") = send(kind, text.toByteArray())
