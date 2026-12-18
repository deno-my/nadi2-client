package com.nadi2.client.data.settings

/** What to do about a device whose time zone may not be the account's. */
enum class ZoneStep { NONE, ADOPT, ASK }

/**
 * An account with no zone takes the [device]'s. One with another zone is asked about, once for each
 * pair of zones: [kept] is the pair ([keptZones]) the person last chose to keep.
 */
fun zoneStep(device: String, account: String?, kept: String?): ZoneStep = when {
    account == null -> ZoneStep.ADOPT
    account == device || kept == keptZones(device, account) -> ZoneStep.NONE
    else -> ZoneStep.ASK
}

fun keptZones(device: String, account: String): String = "$device|$account"

/** The place a zone is named after: `America/New_York` is New York. `Etc/GMT-9` is nine hours ahead, so GMT+9. */
fun zonePlace(zone: String): String {
    if (zone.startsWith("Etc/GMT")) {
        return "GMT" + zone.removePrefix("Etc/GMT").map { if (it == '-') '+' else if (it == '+') '-' else it }.joinToString("")
    }
    return zone.substringAfterLast('/').replace('_', ' ')
}
