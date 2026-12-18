package com.bringyour.network.ui.bot.files

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.bringyour.sdk.SidecarFileHost
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/** A single one-shot picker request. Only the worker waits for completion. */
private class BotFilePick(val name: String, val file: File?) {
    private val ready = CountDownLatch(1)
    var target: String? = null
    var uri: Uri? = null
    var unregister: (() -> Unit)? = null

    fun finish() {
        unregister?.invoke()
        ready.countDown()
    }

    fun waitForPicker() = ready.await()
}

/** The picker never accepts commands from the network. The only callers
 * are the person's Share and Export buttons after the warning.
 */
internal class BotFileHost(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val pending = AtomicReference<BotFilePick?>()
    private var launch: ((BotFilePick) -> Unit)? = null

    /** The initiating sign-in must still be current at display and export. */
    fun authorized(current: () -> Boolean, verified: () -> Boolean) = object : SidecarFileHost {
        override fun share(fileJson: String) = send(fileJson, true, current, verified)

        override fun export(fileJson: String) = send(fileJson, false, current, verified)
    }

    private fun send(
        fileJson: String,
        share: Boolean,
        current: () -> Boolean,
        verified: () -> Boolean,
    ): String {
        check(Looper.myLooper() != Looper.getMainLooper())
        if (!verified()) return ""
        val packet = JSONObject(fileJson)
        val name = packet.getString("name")
        val data = Base64.decode(packet.getString("content"), Base64.DEFAULT)
        val file = if (share) BotFileShareCache.stage(context, name, data) else null
        val request = BotFilePick(name, file)
        try {
            check(pending.compareAndSet(null, request))
            main.post {
                if (pending.get() !== request) return@post
                if (!current()) return@post complete(request)
                runCatching { checkNotNull(launch)(request) }.onFailure { complete(request) }
            }
            request.waitForPicker()
            val destination = JSONObject()
            if (share) {
                destination.put("kind", "share")
                destination.put("target", request.target ?: return "")
            } else {
                val uri = request.uri ?: return ""
                if (!verified()) return ""
                check(uri.scheme == "content")
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                destination.put("kind", "folder")
                destination.put("target", uri.authority.orEmpty())
            }
            return destination.toString()
        } finally {
            data.fill(0)
            if (request.target == null) file?.parentFile?.deleteRecursively()
        }
    }

    private fun complete(request: BotFilePick) {
        if (pending.compareAndSet(request, null)) request.finish()
    }

    /** Android chooser results alone do not say whether a recipient was selected.
     * The private one-use callback records only the package Android reported.
     */
    private fun chooser(request: BotFilePick, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = context.contentResolver.getType(uri) ?: "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(request.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val action = context.packageName + ".file." + UUID.randomUUID()
        val receiver = object : BroadcastReceiver() {
            @Suppress("DEPRECATION")
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != action || pending.get() !== request) return
                request.target = intent.getParcelableExtra<ComponentName>(Intent.EXTRA_CHOSEN_COMPONENT)?.packageName
            }
        }
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val callback = PendingIntent.getBroadcast(
            context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_ONE_SHOT or mutable,
        )
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        request.unregister = {
            context.unregisterReceiver(receiver)
            callback.cancel()
        }
        return Intent.createChooser(send, null, callback.intentSender)
    }

    /** The activity owns both launchers. Dispose also releases a worker
     * waiting when the person leaves the network or closes the app.
     */
    @Composable
    fun Pickers() {
        val create = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
        ) { uri ->
            pending.get()?.takeIf { it.file == null }?.let {
                it.uri = uri
                complete(it)
            }
        }
        val share = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            pending.get()?.takeIf { it.file != null }?.let(::complete)
        }
        DisposableEffect(this) {
            launch = { request ->
                val file = request.file
                if (file == null) create.launch(request.name)
                else share.launch(chooser(request, file))
            }
            onDispose {
                launch = null
                pending.get()?.let(::complete)
            }
        }
    }
}
