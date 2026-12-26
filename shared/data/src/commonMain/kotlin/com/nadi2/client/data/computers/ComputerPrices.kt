package com.nadi2.client.data.computers

import com.nadi2.client.data.onboarding.ComputerPricing
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate

/** An hour of a computer now, in millionths of a dollar, and the [usual] price where a promotion changes it. */
data class HourPrice(val now: Long, val usual: Long? = null)

/** How much a running promotion takes off, and the last day it does. */
data class ComputerPromo(val percentOff: Int, val lastDay: LocalDate)

/** What an hour of [size] costs; null where the server gives no price. */
fun ComputerPricing.hourOf(size: MachineSize): HourPrice? {
    val rate = sizes[size.wire] ?: return null
    val price = if (promoActive && rate.effectiveMicros != rate.listMicros) HourPrice(rate.effectiveMicros, rate.listMicros) else HourPrice(rate.listMicros)
    return price.takeIf { it.now > 0 }
}

/** The promotion that runs, by the prices of the smallest size, as on the web; null without one. */
val ComputerPricing.promo: ComputerPromo?
    get() {
        val lastDay = lastPromoDay?.takeIf { promoActive } ?: return null
        val rate = MachineSize.entries.firstNotNullOfOrNull { sizes[it.wire] }?.takeIf { it.listMicros > 0 } ?: return null
        val percentOff = (100 * (1 - rate.effectiveMicros.toDouble() / rate.listMicros)).roundToInt()
        return if (percentOff > 0) ComputerPromo(percentOff, lastDay) else null
    }

/** How long after the server's answer its prices change; null when no promotion ends. */
val ComputerPricing.changesIn: Duration?
    get() {
        val ends = promoEndsAt?.takeIf { promoActive } ?: return null
        val now = serverNow ?: return null
        // A second past the end, so that the server has changed them too.
        return (ends - now).coerceAtLeast(Duration.ZERO) + 1.seconds
    }
