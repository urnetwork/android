package com.bringyour.network.ui.settings.devices

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal data class MemberDevice(
    val id: String,
    val name: String,
    val thisDevice: Boolean,
    val state: String,
    val readOnly: Boolean,
    val ephemeral: Boolean,
    val admittedMillis: Long,
    val lastChangeMillis: Long,
)

internal enum class LossReason(val wireName: String) { Lost("lost"), Compromise("compromise") }

internal data class DeviceLoss(val reason: LossReason, val lostAtMillis: Long = 0, val sinceN: Long = 0) {
    fun valid() = when (reason) {
        LossReason.Lost -> lostAtMillis == 0L && sinceN == 0L
        LossReason.Compromise -> lostAtMillis > 0 && sinceN >= 0
    }
}

internal data class RevokeItem(val effect: String, val kind: String, val name: String, val idHex: String, val position: Long)

internal sealed interface DevicePreview {
    data class Plan(
        val id: String, val deviceId: String, val deviceName: String, val reason: String,
        val sinceN: Long, val sinceMillis: Long, val items: List<RevokeItem>,
        val signatures: Int, val presence: Boolean,
    ) : DevicePreview

    data class Refusal(val code: String, val message: String, val parksSelfPosition: Long) : DevicePreview
}

/** A single native read scope proving that the opening sign-in owns the Core admission.
 * Implementations must discard answers when that scope changes, including on a same-handle re-pair.
 * The current mobile SDK's unscoped device reads cannot open such a scope.
 */
internal abstract class OtherDeviceReader {
    val scopeKey = Any()
    abstract val thisDeviceId: String
    /** A native scope becomes inactive permanently and publishes its invalidation even while the page is idle. */
    abstract val active: StateFlow<Boolean>
    val current: Boolean get() = active.value
    abstract suspend fun devices(): List<MemberDevice>?
    abstract suspend fun preview(target: MemberDevice, loss: DeviceLoss): DevicePreview?
}

internal sealed interface DeviceReviewPage {
    data object Coming : DeviceReviewPage
    data object Unavailable : DeviceReviewPage
    class Loading : DeviceReviewPage
    class Devices(val rows: List<MemberDevice>) : DeviceReviewPage
    class Choose(val device: MemberDevice, val previous: DeviceLoss? = null) : DeviceReviewPage
    class Refused(val target: MemberDevice, val loss: DeviceLoss, val refusal: DevicePreview.Refusal) : DeviceReviewPage
    class Review(
        val target: MemberDevice, val loss: DeviceLoss, val plan: DevicePreview.Plan,
        val selectedKeys: List<RevokeItem>,
    ) : DeviceReviewPage
    class Selected(val review: Review) : DeviceReviewPage
}

private fun identifier(value: String): Boolean {
    val id = try { UUID.fromString(value) } catch (_: IllegalArgumentException) { return false }
    return id.toString() == value && (id.mostSignificantBits != 0L || id.leastSignificantBits != 0L)
}

private fun otherDevices(rows: List<MemberDevice>, self: String): List<MemberDevice>? {
    if (!identifier(self) || rows.singleOrNull { it.thisDevice }?.id != self) return null
    if (rows.any { !identifier(it.id) || it.state !in setOf("live", "pending", "parked", "stale", "revoked") ||
            it.admittedMillis < 0 || it.lastChangeMillis < 0 } || rows.map { it.id }.toSet().size != rows.size) return null
    return rows.filter { it.id != self }
}

private fun DevicePreview.Plan.matches(target: MemberDevice, loss: DeviceLoss, self: String): Boolean {
    if (!identifier(id) || deviceId != target.id || reason != loss.reason.wireName || signatures < 1 ||
        sinceN < 0 || sinceMillis < 0 || (target.name.isNotEmpty() && deviceName.isNotEmpty() && deviceName != target.name)
    ) return false
    if (loss.reason == LossReason.Lost && (sinceN != 0L || sinceMillis != 0L)) return false
    if (loss.reason == LossReason.Compromise && (sinceN == 0L || (loss.sinceN != 0L && sinceN != loss.sinceN))) return false
    if (items.any { it.effect !in setOf("park", "void", "stands", "reseal", "key", "lose") ||
            it.kind.isEmpty() || it.position < 0 || it.idHex.isEmpty() || it.idHex.length % 2 != 0 ||
            it.idHex.any { c -> c !in '0'..'9' && c !in 'a'..'f' } || (it.effect == "key" && it.kind != "key")
        }) return false
    val targetHex = target.id.replace("-", "")
    if (loss.reason == LossReason.Lost && items.any {
            it.effect != "key" && it.effect != "lose" && !(it.effect == "stands" && it.kind == "revocation" && it.idHex == targetHex)
        }) return false
    val selfHex = self.replace("-", "")
    if (items.any { it.effect == "park" && it.kind == "device" && it.idHex == selfHex }) return false
    val voidKeys = items.filter { it.effect == "void" && it.kind == "key" }.map { it.idHex }.toSet()
    val offered = items.filter { it.effect == "key" }.map { it.idHex }
    return offered.toSet().size == offered.size && offered.none { it in voidKeys }
}

/** Owned by one visible Settings entry, on the main thread. Page identity retires queued taps and late answers. */
internal class OtherDeviceReview {
    private val displayed = MutableStateFlow<DeviceReviewPage>(DeviceReviewPage.Coming)
    val pages = displayed.asStateFlow()
    private var source: OtherDeviceReader? = null

    val page: DeviceReviewPage get() = if (source?.current == false) DeviceReviewPage.Unavailable else displayed.value

    fun close() {
        source = null
        displayed.value = DeviceReviewPage.Coming
    }

    suspend fun open(reader: OtherDeviceReader?) {
        close()
        if (reader == null) return
        source = reader
        val opening = DeviceReviewPage.Loading()
        displayed.value = opening
        val rows = read(reader) { reader.devices()?.let { otherDevices(it, reader.thisDeviceId) } }
        if (source === reader && displayed.value === opening) {
            displayed.value = if (reader.current && rows != null) DeviceReviewPage.Devices(rows) else DeviceReviewPage.Unavailable
        }
    }

    fun choose(shown: DeviceReviewPage.Devices, device: MemberDevice) {
        if (page === shown && shown.rows.any { it === device }) displayed.value = DeviceReviewPage.Choose(device)
    }

    suspend fun preview(shown: DeviceReviewPage.Choose, loss: DeviceLoss) {
        val reader = source ?: return
        if (page !== shown || !loss.valid() || shown.device.thisDevice || shown.device.id == reader.thisDeviceId) return
        val opening = DeviceReviewPage.Loading()
        displayed.value = opening
        val answer = read(reader) { reader.preview(shown.device, loss) }
        if (source !== reader || displayed.value !== opening) return
        displayed.value = when {
            !reader.current -> DeviceReviewPage.Unavailable
            answer is DevicePreview.Refusal && answer.code.isNotBlank() && answer.parksSelfPosition >= 0 ->
                DeviceReviewPage.Refused(shown.device, loss, answer)
            answer is DevicePreview.Plan && answer.matches(shown.device, loss, reader.thisDeviceId) -> {
                val plan = answer.copy(items = answer.items.toList())
                DeviceReviewPage.Review(shown.device, loss, plan, plan.items.filter { plan.presence && it.effect == "key" })
            }
            else -> DeviceReviewPage.Unavailable
        }
    }

    fun setKey(shown: DeviceReviewPage.Review, key: RevokeItem, checked: Boolean) {
        if (page !== shown || !shown.plan.presence || key.effect != "key" || shown.plan.items.none { it === key }) return
        val keys = shown.plan.items.filter { it.effect == "key" && if (it === key) checked else it in shown.selectedKeys }
        displayed.value = DeviceReviewPage.Review(shown.target, shown.loss, shown.plan, keys)
    }

    fun reviewSelection(shown: DeviceReviewPage.Review) {
        if (page === shown) displayed.value = DeviceReviewPage.Selected(shown)
    }

    fun editSelection(shown: DeviceReviewPage.Selected) {
        if (page === shown) {
            val r = shown.review
            displayed.value = DeviceReviewPage.Review(r.target, r.loss, r.plan, r.selectedKeys)
        }
    }

    fun changeReason(shown: DeviceReviewPage) {
        if (page !== shown) return
        displayed.value = when (shown) {
            is DeviceReviewPage.Refused -> DeviceReviewPage.Choose(shown.target, shown.loss)
            is DeviceReviewPage.Review -> DeviceReviewPage.Choose(shown.target, shown.loss)
            else -> return
        }
    }

    private suspend fun <T> read(reader: OtherDeviceReader, load: suspend () -> T?): T? {
        if (!reader.current) return null
        return try { load() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
    }
}
