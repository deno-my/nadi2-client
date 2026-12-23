package com.nadi2.client.core

/** Where most people have their email, the most common first. The web's own list. */
private val CommonEmailDomains = listOf(
    "gmail.com", "icloud.com", "outlook.com", "hotmail.com", "yahoo.com", "proton.me", "protonmail.com", "qq.com", "163.com", "126.com",
    "live.com", "me.com", "msn.com", "aol.com", "googlemail.com", "foxmail.com", "ymail.com", "gmx.com", "mail.com", "email.com",
)

private val ComTypos = setOf("con", "cmo", "ocm", "vom", "xom", "dom", "cpm", "comm", "coom", "come")

/**
 * The address [email] was probably meant to be when its domain looks mistyped, such as
 * `a@gmail.com` for `a@gmial.com`, or null. It follows the web's rule, so both ask the same.
 */
fun suggestEmailCorrection(email: String): String? {
    val trimmed = email.trim()
    val at = trimmed.lastIndexOf('@')
    if (at < 1) return null
    return correctedDomain(trimmed.substring(at + 1).lowercase())?.let { trimmed.substring(0, at + 1) + it }
}

private fun correctedDomain(domain: String): String? {
    if (domain.length > 253 || domain in CommonEmailDomains) return null
    val (name, rawTld) = splitDomain(domain)
    val tld = if (rawTld in ComTypos) "com" else rawTld
    for (known in CommonEmailDomains) {
        val (knownName, knownTld) = splitDomain(known)
        if (domain.replace(".", "") == known.replace(".", "")) return known
        // Short names sit one edit from real domains (gm.com, ge.com), so only longer ones are fuzzy.
        if (knownName.length < 5) continue
        if (name == knownName && editDistance(tld, knownTld) <= 1) return known
        // Typos rarely hit the first letter, while real domains that look alike (cloud.com) often differ there.
        if (tld == knownTld && name.firstOrNull() == knownName.first() && editDistance(name, knownName) <= 1) return known
    }
    return if (tld == rawTld) null else "$name.com"
}

private fun splitDomain(domain: String): Pair<String, String> {
    val dot = domain.lastIndexOf('.')
    return if (dot < 0) domain to "" else domain.substring(0, dot) to domain.substring(dot + 1)
}

/** How many edits, or swaps of two neighbours, turn [a] into [b]. */
private fun editDistance(a: String, b: String): Int {
    val cells = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in 0..a.length) for (j in 0..b.length) {
        var value = maxOf(i, j)
        if (i > 0 && j > 0) {
            value = minOf(cells[i - 1][j] + 1, cells[i][j - 1] + 1, cells[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) value = minOf(value, cells[i - 2][j - 2] + 1)
        }
        cells[i][j] = value
    }
    return cells[a.length][b.length]
}
