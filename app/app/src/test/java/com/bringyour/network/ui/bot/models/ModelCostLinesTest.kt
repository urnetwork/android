package com.bringyour.network.ui.bot.models

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelCostLinesTest {
    /** The share is of all of the input, cut and not rounded up, and nothing is said of figures that don't add up. */
    @Test
    fun cachedShare() {
        val model = ModelCacheShare("model-a", input = 100, cached = 78, writes = 12)
        assertEquals("78%", modelCacheShare(model, Locale.US))
        assertEquals("66.66%", modelCacheShare(model.copy(input = 3, cached = 2), Locale.US))
        assertEquals("0%", modelCacheShare(model.copy(cached = 0), Locale.US))
        for (wrong in listOf(model.copy(input = 0, cached = 0), model.copy(cached = 101), model.copy(cached = -1), model.copy(writes = -1))) {
            assertNull(modelCacheShare(wrong, Locale.US))
        }
    }
}
