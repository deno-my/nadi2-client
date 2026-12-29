package com.nadi2.client.computer.live

import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.host.ScreenAction
import com.nadi2.client.data.live.LiveAsk

/**
 * Whether an action may buy something or enters card details, by what is in the window. It is asked before every
 * press, Return, Space and text, and for each the answer is a reason to ask the person, or null to go on. Nothing the
 * server says can take a question away. When it is not sure, it asks.
 */
internal class BuyingCheck(private val page: LivePage) {
    /** Whether nothing may be pressed at all: a dialog that could confirm a payment is open, or nothing of the window can be read. */
    val refusesPresses: Boolean get() {
        val dialog = page.dialog ?: return page.controls.isEmpty()
        val words = dialog.flatMap(LivePage::words)
        return words.isEmpty() || dialog.any { LivePage.isField(it) && CardFields.isCard(it.name) } || words.any { it in BuyingWords.buys || it in BuyingWords.shop || Money.isIn(it) }
    }

    fun press(control: UiControl): LiveAsk? {
        // Such as the text of a button, or the picture in it.
        val around = control.bounds.center?.let { middle -> page.controls.filter { it !== control && it.role in PRESSED && middle in it.bounds } }.orEmpty()
        if (!LivePage.isField(control) && (listOf(control) + around).any(::buys)) return LiveAsk.Buys
        if (!page.isShop || LivePage.isField(control) || control.role in CHOICES) return null
        val name = LivePage.words(control).firstOrNull { words -> words.any(Char::isLetter) } ?: return LiveAsk.MayBuy
        val isRepeated = page.controls.count { it.role == control.role && LivePage.words(it).any { words -> BuyingWords.plain(words) == BuyingWords.plain(name) } } > 1
        return if (isRepeated || LivePage.words(control).filter { it.any(Char::isLetter) }.any { it !in BuyingWords.harmless }) LiveAsk.MayBuy else null
    }

    /** Return presses the control that has the keyboard, or the main button of the form around a field. */
    fun enter(): LiveAsk? {
        val focused = page.focused
        if (focused != null) {
            if (!LivePage.isField(focused) && focused.role in PRESSED) return press(focused)
            if (focused.role == "AXTextArea" || focused.role == "AXSearchField" || LivePage.isField(focused) && focused.name in BuyingWords.search) return null
            if (focused.text.trim() == page.address) return null
        }
        return when {
            mainButtons(focused).any(::buys) -> LiveAsk.Buys
            page.isShop -> LiveAsk.MayBuy
            else -> null
        }
    }

    /** Those a form with [field] may be sent with. Without a field that is known it can be any. */
    private fun mainButtons(field: UiControl?): List<UiControl> {
        fun isButton(control: UiControl) = control.role == "AXButton"
        if (field == null || page.isShop) return page.controls.filter(::isButton)
        val after = page.controls.subList(page.controls.indexOf(field) + 1, page.controls.size)
        // The next form begins with a field after a button.
        val end = after.indices.firstOrNull { at -> LivePage.isField(after[at]) && after.subList(0, at).any(::isButton) } ?: after.size
        return after.subList(0, end).filter(::isButton).ifEmpty { page.controls.filter(::isButton) }
    }

    /** Space presses the control that has the keyboard, and is only text in a field. */
    fun space(): LiveAsk? {
        val focused = page.focused ?: return enter()
        return if (LivePage.isField(focused)) null else press(focused)
    }

    /** [text] goes into [field], or to what has the keyboard when that cannot be told. */
    fun text(field: UiControl?, text: String): LiveAsk? = when {
        text.isBlank() -> null
        CardFields.isNumber(text) -> LiveAsk.CardDetails
        // It is not known where it goes, or what that is for.
        field == null || field.name.isBlank() -> LiveAsk.CardDetails.takeIf { page.hasCardFields }
        else -> LiveAsk.CardDetails.takeIf { isCard(field) }
    }

    fun isCard(field: UiControl): Boolean = CardFields.isCard(field.name) || page.hasCardFields && CardFields.isPartOfCard(field.name)

    private fun buys(control: UiControl) = !LivePage.isField(control) && LivePage.words(control).any { it in BuyingWords.buys }

    private companion object {
        /** What a press on something in it reaches. */
        val PRESSED = setOf("AXButton", "AXLink", "AXMenuItem", "AXMenuButton", "AXCheckBox", "AXRadioButton", "AXPopUpButton", "AXTab")

        /** These choose, and the button after them does it. */
        val CHOICES = setOf("AXCheckBox", "AXRadioButton", "AXPopUpButton", "AXTab", "AXSlider", "AXDisclosureTriangle", "AXScrollBar", "AXIncrementor")
    }
}

/** What an action is for the buying check. [isPress] when it may press a control, also by a key. */
internal class Asks(val isPress: Boolean, val why: LiveAsk?)

/** Return, Space and typed line breaks go through it like a click, and card details like a purchase. */
internal fun BuyingCheck.of(action: ScreenAction, control: UiControl?, page: LivePage): Asks {
    val field = control ?: page.focused
    fun typed(text: String, into: UiControl?): Asks {
        val why = text(into, text)
        val isLineBreak = text.any { it == '\n' || it == '\r' } && into?.role != "AXTextArea"
        val isSpace = into == null || !LivePage.isField(into)
        return when {
            isLineBreak -> Asks(true, enter() ?: why)
            isSpace && ' ' in text -> Asks(true, space() ?: why)
            else -> Asks(false, why)
        }
    }
    return when (action) {
        is ScreenAction.Click -> Asks(true, control?.let(::press) ?: LiveAsk.MayBuy.takeIf { control == null })
        is ScreenAction.SetValue if control != null && !LivePage.isField(control) -> Asks(true, press(control) ?: LiveAsk.Buys.takeIf { action.value in BuyingWords.buys })
        is ScreenAction.SetValue -> typed(action.value, field)
        is ScreenAction.Fill -> typed(action.value, field)
        is ScreenAction.Type -> typed(action.text, field)
        is ScreenAction.Key -> when (action.key.lowercase()) {
            "return", "enter", "kp_enter", "numpadenter", "\n", "\r" -> Asks(true, enter())
            "space", "spacebar", " " -> Asks(true, space())
            else -> {
                // A number can also be typed key by key, or pasted.
                val writes = if (action.modifiers.isEmpty() || action.modifiers.all { it == "shift" }) action.key.length == 1 else action.key.equals("v", ignoreCase = true)
                Asks(false, if (writes) text(page.focused, action.key) else null)
            }
        }
        is ScreenAction.Scroll, is ScreenAction.Menu, is ScreenAction.Wait -> Asks(false, null)
    }
}
