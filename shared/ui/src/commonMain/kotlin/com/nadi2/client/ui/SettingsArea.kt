package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

/**
 * A section of Settings made of pages over one another, the same on a phone and on a computer: a
 * phone slides each in over the one before, and a computer shows the last with a way back.
 * [SettingsModels.areas] holds the ones the server can serve.
 */
@Stable
interface SettingsArea {
    /** The section came into sight: what it shows is read again. */
    fun open()

    /** The section went out of sight: what should not stay, such as a value in plain sight, goes. */
    fun leave() = Unit

    /** Goes a page back; false on the first one. */
    fun back(): Boolean

    /** The pages open now, from the section's own on. */
    @Composable
    fun pages(): List<SettingsAreaPage>

    /** The questions over the pages, in dialogs. */
    @Composable
    fun Questions() = Unit
}

/** One page of a [SettingsArea]; pages with the same [id] are the same page. */
class SettingsAreaPage(
    val id: Any,
    val title: String,
    /** Under the title, on a computer. */
    val subtitle: String? = null,
    /** Has figures side by side, so a computer gives it more width. */
    val wide: Boolean = false,
    /** Fills a phone's sheet and scrolls by itself, as with a button that stays at the bottom. */
    val fills: Boolean = false,
    val content: @Composable () -> Unit,
)
