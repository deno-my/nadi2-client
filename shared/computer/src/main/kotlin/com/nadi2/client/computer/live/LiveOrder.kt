package com.nadi2.client.computer.live

import com.nadi2.client.computer.UiControl

/** What the window says is bought, as it is written there. Null is what is not there, or not for certain. */
internal data class LiveOrder(val item: String?, val total: String?, val seller: String?) {
    companion object {
        private const val MOST_ITEMS = 6
        private const val MOST_ITEM = 200
        private const val MOST_WORDS = 80
        private val COUNT = Regex("\\d{1,3}")

        /** [pressed] may have the price on it. */
        fun on(page: LivePage, pressed: UiControl?): LiveOrder {
            val rows = rows(page.controls)
            val totals = rows.withIndex().filter { (_, row) -> row.any(LivePage::isTotal) }.mapNotNull { (at, row) -> price(row.dropWhile { !LivePage.isTotal(it) }, rows.getOrNull(at + 1))?.let { at to it } }
            // Two that differ say nothing for certain.
            val onPage = totals.map { it.second }.distinct().singleOrNull()
            val onButton = pressed?.let(LivePage::words)?.firstNotNullOfOrNull(Money::of)
            val item = totals.firstOrNull()?.let { items(rows.take(it.first)) } ?: heading(page.controls).takeIf { totals.isEmpty() }
            return LiveOrder(item?.short(MOST_ITEM), onButton ?: onPage, seller(page))
        }

        /** The words of each line of the window, from left to right. */
        private fun rows(controls: List<UiControl>): List<List<String>> {
            val rows = mutableListOf<Pair<Double, MutableList<UiControl>>>()
            for (control in controls.filterNot(LivePage::isField).filter { it.role != "AXButton" && LivePage.words(it).isNotEmpty() }.sortedBy { it.bounds.y }) {
                val middle = control.bounds.y + control.bounds.height / 2.0
                val row = rows.lastOrNull()?.takeIf { control.bounds.y < it.first }
                if (row != null) row.second += control else rows += middle to mutableListOf(control)
            }
            return rows.map { (_, row) -> row.sortedBy { it.bounds.x }.flatMap { LivePage.words(it).distinct() } }
        }

        private fun price(row: List<String>, below: List<String>?): String? {
            val here = row.filter(Money::isIn)
            if (here.isNotEmpty()) return here.singleOrNull()?.let(Money::of)
            return below?.singleOrNull()?.takeIf(Money::isAll)?.let(Money::of)
        }

        private fun items(above: List<List<String>>): String? = above.mapNotNull { row ->
            if (row.none(Money::isIn) || row.any { it in BuyingWords.notTotal }) return@mapNotNull null
            val name = row.firstOrNull { words -> words.any(Char::isLetter) && !Money.isAll(words) } ?: return@mapNotNull null
            val count = row.firstOrNull { COUNT.matches(it) }
            name.short(MOST_WORDS) + count?.let { " ($it)" }.orEmpty()
        }.takeIf { it.isNotEmpty() }?.let { all -> all.take(MOST_ITEMS).joinToString(", ") + if (all.size > MOST_ITEMS) ", +${all.size - MOST_ITEMS}" else "" }

        private fun heading(controls: List<UiControl>): String? = controls.firstOrNull { it.role == "AXHeading" }?.let(LivePage::words)?.firstOrNull()

        private fun seller(page: LivePage): String? {
            val named = page.controls.filterNot(LivePage::isField).flatMap(LivePage::words).firstNotNullOfOrNull { BuyingWords.seller.after(it)?.takeIf(String::isNotBlank) }
            return listOfNotNull(named?.short(MOST_WORDS), page.site).joinToString(", ").ifEmpty { null }
        }

        /** On one line, without what cannot be seen, and cut. */
        internal fun String.short(most: Int): String = replace(Regex("[\\p{Cf}\\p{Cc}]"), " ").replace(Regex("\\s+"), " ").trim().let { if (it.length <= most) it else it.take(most - 1).trimEnd() + "…" }
    }
}
