package com.bringyour.network.goapp

import android.content.Context
import com.bringyour.sdk.GoAppEngine
import com.bringyour.sdk.GoAppEngineHost
import com.bringyour.sdk.GoAppEngineListener

/**
 * The sdk's way to a hidden web view for Go apps (sidecar DESIGN-COMPUTE.md section 58, CO-194). An app that came without
 * the compiler builds with the one it downloaded, which lies at [packPath], "" while it isn't here whole. Any thread.
 */
class SdkGoAppEngineHost(context: Context, private val packPath: () -> String) : GoAppEngineHost {
    private val engines = GoAppEngines(context)
    private val toolchain = GoAppToolchain(context.assets)

    override fun hasGoToolchain(): Boolean = toolchain.isHere()

    override fun openGoAppEngine(page: ByteArray, toolchain: Boolean, listener: GoAppEngineListener): GoAppEngine {
        val pack = if (toolchain && !hasGoToolchain()) packPath() else ""
        val engine = engines.open(page, toolchain, pack, object : GoAppEngines.Listener {
            override fun received(message: ByteArray) = listener.received(message)

            override fun ended(reason: String) = listener.ended(reason)
        })
        return object : GoAppEngine {
            override fun send(message: ByteArray) = engine.send(message)

            override fun close() = engine.close()
        }
    }
}
