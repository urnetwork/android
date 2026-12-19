package com.bringyour.network.ui.account.cloud

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SDK labels and regions must match a complete current read. */
class CloudRegionPriceTest {
    private val regions = listOf("us-east-2", "eu-west-1")
    private val line = "AWS, and whoever holds this AWS account, could change what it boots without your devices seeing"
    private val first = """{"region":"us-east-2","hour_nano_usd":23000000,"round_trip_micros":50001,"label":"AP",
        "holder":"AWS","disclosure":"$line","preferred":false}"""
    private val second = """{"region":"eu-west-1","hour_nano_usd":25200000,"round_trip_micros":50000,"label":"AP",
        "holder":"AWS","disclosure":"$line","preferred":true}"""
    private val answer = "[$first,$second]"

    @Test
    fun theCheapestWithinTheCutoffIsTheOnlyRecommendation() {
        val rows = checkNotNull(cloudRegionPrices(answer, regions))
        assertFalse(rows.first().preferred)
        assertTrue(rows.last().preferred)
        assertEquals("us-east-2 · \$0.023/h · 50.001 ms", rows.first().summary(Locale.US))
        assertTrue(rows.last().summary(Locale.GERMANY).contains("0,0252"))
        val slow = answer.replace("50000,", "50001,").replace("true", "false")
        assertTrue(checkNotNull(cloudRegionPrices(slow, regions)).none { it.preferred })
    }

    @Test
    fun refuseAmbiguousMissingOrInconsistentRows() {
        for (bad in listOf(
            null, "", "[]", "[$first]", "[$second,$first]", "[$first,$first]",
            answer.replace("AP", "A1"), answer.replace("AWS", "seller"), answer.replace("50001", "49999"),
            answer.replace("23000000", "0"), answer.replace("50000,", "-1,"),
            answer.replace("true", "false"), answer.replace("false", "true"),
            answer.replace(line, "ok"), answer.replace("eu-west-1", "eu-west-2"),
        )) assertNull(bad, cloudRegionPrices(bad, regions))
        assertNull(cloudRegionPrices(answer, regions.take(1)))
        assertNull(cloudRegionPrices(answer, regions + "us-east-2"))
    }

    @Test
    fun onlyAnExplicitOfferedSizeAndBoundedDiskOnAnEnclaveCanAsk() {
        val ask = RegionChoice(CloudKind.AGENTS_ENCLAVE, "cpu-2", 10)
        assertTrue(ask.valid())
        assertTrue(ask.copy(kind = CloudKind.INDEXER_ENCLAVE, diskGiB = 16_384).valid())
        assertFalse(ask.copy(kind = CloudKind.INDEXER).valid())
        assertFalse(ask.copy(shape = "").valid())
        assertFalse(ask.copy(diskGiB = 9).valid())
        assertFalse(ask.copy(diskGiB = 16_385).valid())
    }
}
