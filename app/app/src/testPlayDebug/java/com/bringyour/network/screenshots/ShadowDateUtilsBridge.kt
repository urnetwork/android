package com.bringyour.network.screenshots

import android.icu.util.Calendar
import java.time.Year
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** The year of the samples' fixed dates, which the baselines were drawn in. */
private const val SAMPLE_YEAR = 2026

/**
 * Android leaves the year out beside a date of the current one. The samples' dates stay in [SAMPLE_YEAR], so their year
 * counts as the current one too: without this their pictures would differ from their baselines after a new year.
 */
@Implements(className = "android.text.format.DateUtilsBridge")
class ShadowDateUtilsBridge {
    companion object {
        @JvmStatic
        @Implementation
        fun isThisYear(date: Calendar): Boolean = date.get(Calendar.YEAR) in listOf(SAMPLE_YEAR, Year.now().value)
    }
}
