package com.bringyour.network.acceptance

internal const val PHYSICAL_LOCAL_NAT_FIELD = "localNat"

/**
 * The connected multi client's local nat, the local route, from one
 * DeviceLocal.localRouteNatStats() read: whether a multi client is connected,
 * whether the nat's ledger has admitted it, the flows it holds now and the most
 * it held at once, the flows and packets its ledger refused (and of those, the
 * ones a parent ledger refused while the nat's own had room), the flows a flow
 * cap evicted, the local-route packets dropped while the nat was not admitted,
 * and the device's shared nat ledger (fallback, exit and local nats). Peaks,
 * refusals, evictions and drops belong to one multi client: a new connect
 * starts them again from zero.
 */
internal data class PhysicalLocalNatSample(
    val connected: Boolean,
    val admitted: Boolean,
    val udpFlows: Long,
    val tcpFlows: Long,
    val icmpFlows: Long,
    val flows: Long,
    val udpPeakFlows: Long,
    val tcpPeakFlows: Long,
    val icmpPeakFlows: Long,
    val peakFlows: Long,
    val udpFlowRefusals: Long,
    val tcpFlowRefusals: Long,
    val icmpFlowRefusals: Long,
    val packetRefusals: Long,
    val parentRefusals: Long,
    val udpEvictions: Long,
    val tcpEvictions: Long,
    val icmpEvictions: Long,
    val unadmittedDrops: Long,
    val ledgerUsedBytes: Long,
    val ledgerTotalBytes: Long,
) {
    /** The status and storm row object, in this order, for physicalJsonText. */
    fun fields(): Map<String, Any> = linkedMapOf(
        "connected" to connected, "admitted" to admitted,
        "udpFlows" to udpFlows, "tcpFlows" to tcpFlows, "icmpFlows" to icmpFlows, "flows" to flows,
        "udpPeakFlows" to udpPeakFlows, "tcpPeakFlows" to tcpPeakFlows, "icmpPeakFlows" to icmpPeakFlows,
        "peakFlows" to peakFlows,
        "udpFlowRefusals" to udpFlowRefusals, "tcpFlowRefusals" to tcpFlowRefusals,
        "icmpFlowRefusals" to icmpFlowRefusals, "packetRefusals" to packetRefusals, "parentRefusals" to parentRefusals,
        "udpEvictions" to udpEvictions, "tcpEvictions" to tcpEvictions, "icmpEvictions" to icmpEvictions,
        "unadmittedDrops" to unadmittedDrops,
        "ledgerUsedBytes" to ledgerUsedBytes, "ledgerTotalBytes" to ledgerTotalBytes,
    )
}

/**
 * One local nat read of the captured device, or null without a device or when
 * the read fails, so a sample or status never fails for want of it.
 */
internal fun <Device : Any> physicalLocalNatFields(
    device: Device?,
    read: (Device) -> PhysicalLocalNatSample,
): Map<String, Any>? = device?.let { captured -> runCatching { read(captured).fields() }.getOrNull() }
