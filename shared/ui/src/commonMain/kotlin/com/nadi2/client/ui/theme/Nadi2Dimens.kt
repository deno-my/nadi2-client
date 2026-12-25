package com.nadi2.client.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Control sizes that differ between touch and desktop. The touch values follow the phone app
 * (44-point targets, 48-point buttons); the desktop values follow the web and desktop app
 * made compact (28-point controls, 24-point small ones and menu rows). Everything else (radii, spacing, hairlines) is shared, in [Nadi2Radius],
 * [Nadi2Spacing] and [Nadi2Layout].
 */
data class Nadi2Dimens(
    /** A round icon-only button. */
    val iconButton: Dp,
    /** Icons in bars and rows. */
    val icon: Dp,
    val buttonHeight: Dp,
    val buttonPadding: Dp,
    val buttonRadius: Dp,
    /** Fields, selects, segments and square icon buttons. */
    val controlRadius: Dp,
    val dialogRadius: Dp,
    val dialogPadding: PaddingValues,
    val buttonSmallHeight: Dp,
    val buttonSmallPadding: Dp,
    val buttonIcon: Dp,
    val switchWidth: Dp,
    val switchHeight: Dp,
    val switchThumb: Dp,
    val segmentHeight: Dp,
    val menuItemHeight: Dp,
    val fieldPadding: PaddingValues,
    val searchHeight: Dp,
    val searchRadius: Dp,
    /** A chat row's avatar. */
    val chatAvatar: Dp,
    /** A pinned chat's avatar, in the row of pinned chats at the top of the list, and that item's width. */
    val pinnedAvatar: Dp,
    val pinnedItemWidth: Dp,
    /** A chat row's padding: rows span the list on touch, and are inset pills on desktop. */
    val chatRowPadding: PaddingValues,
    val chatRowInset: Dp,
    val chatRowGap: Dp,
    /** A settings row's minimum height. */
    val settingsRowHeight: Dp,
    /** Your message's widest share of the transcript, and the bot's. */
    val userBubbleMaxFraction: Float,
    val botBubbleMaxFraction: Float,
    /** No message is wider than this, whatever its share of the transcript. */
    val bubbleMaxWidth: Dp,
    /** The messages, the message box and what stands on it are one column, no wider than this in the wide layout. */
    val threadMaxWidth: Dp,
    /** Space between messages. */
    val messageGap: Dp,
    val bubblePadding: PaddingValues,
)

object Nadi2DimensSets {
    val Touch = Nadi2Dimens(
        iconButton = Nadi2Layout.touchTarget,
        icon = 22.dp,
        buttonHeight = Nadi2Layout.controlHeightXl,
        buttonPadding = 20.dp,
        buttonRadius = Nadi2Radius.card,
        controlRadius = Nadi2Radius.control,
        dialogRadius = Nadi2Radius.sheet,
        dialogPadding = PaddingValues(Nadi2Spacing.xl),
        buttonSmallHeight = Nadi2Layout.controlHeightLg,
        buttonSmallPadding = 14.dp,
        buttonIcon = 19.dp,
        switchWidth = 51.dp,
        switchHeight = 31.dp,
        switchThumb = 27.dp,
        segmentHeight = 32.dp,
        menuItemHeight = Nadi2Layout.touchTarget,
        fieldPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        searchHeight = 40.dp,
        searchRadius = Nadi2Radius.row,
        chatAvatar = 52.dp,
        pinnedAvatar = 76.dp,
        pinnedItemWidth = 100.dp,
        chatRowPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        chatRowInset = 0.dp,
        chatRowGap = 12.dp,
        settingsRowHeight = 48.dp,
        userBubbleMaxFraction = 0.82f,
        botBubbleMaxFraction = 0.90f,
        bubbleMaxWidth = Dp.Infinity,
        threadMaxWidth = 720.dp,
        messageGap = 12.dp,
        bubblePadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
    )

    val Desktop = Nadi2Dimens(
        iconButton = Nadi2Layout.controlHeightSm,
        icon = 16.dp,
        buttonHeight = Nadi2Layout.controlHeightSm,
        buttonPadding = 10.dp,
        buttonRadius = Nadi2Radius.mark,
        controlRadius = Nadi2Radius.mark,
        dialogRadius = Nadi2Radius.row,
        dialogPadding = PaddingValues(Nadi2Spacing.lg),
        buttonSmallHeight = Nadi2Layout.controlHeightXs,
        buttonSmallPadding = 8.dp,
        buttonIcon = 14.dp,
        switchWidth = 32.dp,
        switchHeight = 18.dp,
        switchThumb = 14.dp,
        segmentHeight = 24.dp,
        menuItemHeight = Nadi2Layout.controlHeightXs,
        fieldPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
        searchHeight = Nadi2Layout.controlHeightSm,
        searchRadius = Nadi2Radius.mark,
        chatAvatar = 34.dp,
        pinnedAvatar = 40.dp,
        pinnedItemWidth = 72.dp,
        chatRowPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        chatRowInset = 8.dp,
        chatRowGap = 10.dp,
        settingsRowHeight = Nadi2Layout.touchTarget,
        userBubbleMaxFraction = 0.70f,
        botBubbleMaxFraction = 0.85f,
        bubbleMaxWidth = Nadi2Layout.bubbleMaxWidth,
        threadMaxWidth = Nadi2Layout.threadMaxWidth,
        messageGap = 14.dp,
        bubblePadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    )

    fun of(formFactor: Nadi2FormFactor): Nadi2Dimens = when (formFactor) {
        Nadi2FormFactor.TOUCH -> Touch
        Nadi2FormFactor.DESKTOP -> Desktop
    }
}
