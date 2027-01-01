package com.bringyour.network.screenshots

import android.text.format.DateUtils
import java.time.Instant
import java.time.ZoneOffset
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The year of the samples' fixed dates, which the baselines were drawn in. */
private const val SAMPLE_YEAR = 2026

/**
 * A date that is over a week away has its year beside it once that isn't the year of now, which the app reads from the
 * computer's clock. The samples' dates stay in [SAMPLE_YEAR], so such a date of that year never names it here: without
 * this the pictures would differ from their baselines after a new year.
 */
@Implements(DateUtils::class)
class ShadowDateUtils {
    companion object {
        @JvmStatic
        @Implementation
        fun getRelativeTimeSpanString(time: Long, now: Long, minResolution: Long, flags: Int): CharSequence {
            val saysItself = flags and (DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NO_YEAR) != 0
            val sample = Instant.ofEpochMilli(time).atZone(ZoneOffset.UTC).year == SAMPLE_YEAR
            val long = Long::class.javaPrimitiveType!!
            return Shadow.directlyOn<CharSequence, DateUtils>(
                DateUtils::class.java,
                "getRelativeTimeSpanString",
                ClassParameter.from(long, time),
                ClassParameter.from(long, now),
                ClassParameter.from(long, minResolution),
                ClassParameter.from(Int::class.javaPrimitiveType!!, if (sample && !saysItself) flags or DateUtils.FORMAT_NO_YEAR else flags),
            )
        }
    }
}
