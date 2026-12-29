package com.nadi2.client.computer.live

import com.nadi2.client.computer.UiControl

/** What this app itself read of the window, for the buying check and its question. Nothing a model or the server says is in it. */
internal class LivePage(val controls: List<UiControl>, /** The windows in it that are dialogs, by number. */ private val dialogs: Set<Long> = emptySet()) {
    val focused: UiControl? = controls.lastOrNull { it.focused }

    /** The address a browser shows, without what comes after the site when the browser hides that. */
    val address: String? = controls.filter { it.role in FIELDS && ADDRESS.matches(it.text.trim()) }.minByOrNull { it.bounds.y }?.text?.trim()

    /** Its site. */
    val site: String? get() = address?.substringAfter("://")?.substringBefore('/')?.substringBefore(':')?.removePrefix("www.")

    /** What an open dialog or sheet of the window shows; null without one. */
    val dialog: List<UiControl>? = run {
        val sheets = controls.filter { it.role == "AXSheet" }
        controls.filter { control ->
            control.id.substringBefore('/').toLongOrNull() in dialogs || sheets.any { sheet -> control === sheet || control.bounds.center?.let { it in sheet.bounds } == true }
        }.takeIf { dialogs.isNotEmpty() || sheets.isNotEmpty() }
    }

    val hasCardFields: Boolean = controls.any { isField(it) && CardFields.isCard(it.name) }

    /** Whether it looks like a shop or a checkout. A long text only speaks of such things. */
    val isShop: Boolean = run {
        val labels = controls.flatMap(::words).filter { it.length <= LABEL }
        hasCardFields || address?.let { SHOP_ADDRESS.containsMatchIn(it) } == true || labels.any { it in BuyingWords.shop } ||
            labels.any(Money::isIn) && labels.any(::isTotal)
    }

    companion object {
        private val FIELDS = setOf("AXTextField", "AXComboBox", "AXSearchField")
        private val ADDRESS = Regex("(?:https?://)?(?:[\\p{L}\\p{N}-]+\\.)+\\p{L}{2,}(?::\\d+)?(?:/\\S*)?")
        private val SHOP_ADDRESS = Regex("checkout|cart|basket|payment", RegexOption.IGNORE_CASE)
        private const val LABEL = 60

        /** All that a control says, but not what stands in a field. */
        fun words(control: UiControl): List<String> = listOfNotNull(control.name, control.text.takeUnless { isField(control) }).filter { it.isNotBlank() }

        /** Whether something can be typed into it. */
        fun isField(control: UiControl) = control.editable || control.role in FIELDS || control.role == "AXTextArea"

        fun isTotal(text: String) = text in BuyingWords.total && text !in BuyingWords.notTotal
    }
}

/** Prices, in any language: a currency beside a number. */
internal object Money {
    private const val NUMBER = "[.,]?\\p{Nd}(?:[\\p{Nd}.,٫٬]|[ \\u00A0\\u202F](?=\\p{Nd}{3}))*"
    private const val CODES = "RM|MYR|Rp|IDR|USD|SGD|AUD|CAD|EUR|GBP|JPY|CNY|RMB|KRW|THB|VND|INR|SAR|AED|EGP|BRL|MXN|CHF|SEK|NOK|DKK|PLN|TWD|HKD|PHP"
    private const val AFTER = "元|円|원|บาท|đ|ر\\.س|د\\.إ|ج\\.م|ريال|درهم|ரூ"
    private val PRICE = Regex("(?:(?<!\\p{L})\\p{L}{1,3}\\$|\\p{Sc}|(?<![\\p{L}])(?:$CODES))\\.? ?$NUMBER|$NUMBER ?(?:\\p{Sc}|(?:$CODES|$AFTER)(?!\\p{L}))|ரூ\\.? ?$NUMBER", RegexOption.IGNORE_CASE)

    fun isIn(text: String): Boolean = PRICE.containsMatchIn(text)

    /** The only price in [text]; null without one or with several. */
    fun of(text: String): String? = PRICE.findAll(text).toList().singleOrNull()?.value?.trim()?.trimEnd('.', ',')

    /** Whether [text] is a price and nothing more. */
    fun isAll(text: String): Boolean = PRICE.matches(text.trim())
}

/** Fields for a payment card, by what they are called. The rules are those the server has for its own browser. */
internal object CardFields {
    private val CARD = listOf(
        "(?:credit|debit)[\\s_-]*card(?:[\\s_-]*(?:number|no|num))?", "信用卡", "银行卡", "銀行卡", "借记卡", "クレジットカード", "デビットカード", "신용카드", "kad (?:kredit|debit)", "kartu (?:kredit|debit)",
        "tarjeta[\\s_-]*de[\\s_-]*(?:crédito|débito)", "carte[\\s_-]*(?:bancaire|de[\\s_-]*crédit)", "kreditkarte", "debitkarte", "cart[aã]o[\\s_-]*de[\\s_-]*(?:crédito|débito)", "بطاقة الائتمان", "บัตรเครดิต", "thẻ tín dụng", "கடன் அட்டை",
        "card[\\s_-]*(?:number|no\\b|num\\b)", "\\bcc[\\s_-]*(?:num|number|exp|csc)", "nombor[\\s_-]*kad", "no\\.?[\\s_-]*kad\\b", "nomor[\\s_-]*kartu", "卡号", "卡號", "カード番号", "카드[\\s_-]*번호", "número[\\s_-]*de[\\s_-]*(?:la[\\s_-]*)?tarjeta",
        "numéro[\\s_-]*de[\\s_-]*(?:la[\\s_-]*)?carte", "kartennummer", "número[\\s_-]*do[\\s_-]*cartão", "رقم البطاقة", "หมายเลขบัตร", "số thẻ", "அட்டை எண்",
        "card[\\s_-]*(?:security|verification)", "(?<![a-z])(?:cvv2?|cvc2?|cvn2?)(?![a-z])", "(?<!\\p{L})csc(?!\\p{L})", "name on card", "nama pada kad",
        "(?:\\d|•|\\*|x){4}[\\s-]+(?:\\d|•|\\*|x){4}[\\s-]+(?:\\d|•|\\*|x){4}",
    ).let { Regex(it.joinToString("|"), RegexOption.IGNORE_CASE) }

    /** These also stand in other forms, so they count beside a field that is a card's for certain. */
    private val COMPANION = listOf(
        "security[\\s_-]*code", "expir", "exp\\.? ?date", "valid (?:thru|until)", "(?<![a-z])mm\\s*/\\s*(?:yy|aa|jj)", "kod keselamatan", "tarikh luput", "tamat tempoh", "kode keamanan", "masa berlaku", "安全[码碼]", "有效期", "有効期限", "セキュリティコード", "보안[\\s_-]*코드",
        "유효[\\s_-]*기간", "código[\\s_-]*de[\\s_-]*seg", "caducidad", "vencimiento", "cryptogramme", "date d.expiration", "sicherheitscode", "prüfziffer", "gültig bis", "ablaufdatum", "validade", "رمز الأمان", "تاريخ الانتهاء", "รหัสความปลอดภัย", "วันหมดอายุ",
        "mã bảo mật", "ngày hết hạn", "பாதுகாப்புக் குறியீடு", "காலாவதி",
    ).let { Regex(it.joinToString("|"), RegexOption.IGNORE_CASE) }

    private val OTHER_CARDS = listOf(
        "gift", "voucher", "coupon", "promo", "loyalty", "reward", "member", "library", "kad (?:ahli|hadiah|pengenalan)", "kartu (?:anggota|hadiah)", "礼品", "禮品", "会员卡", "會員卡", "积分卡", "ギフト", "会員カード", "기프트", "회원카드", "regalo", "socio", "cadeau", "fidélité",
        "geschenk", "mitgliedskarte", "kundenkarte", "presente",
    ).let { Regex(it.joinToString("|"), RegexOption.IGNORE_CASE) }
    private val CODE = Regex("(?<![a-z])(?:cvv2?|cvc2?|cvn2?)(?![a-z])", RegexOption.IGNORE_CASE)

    fun isCard(name: String): Boolean = BuyingWords.plain(name).let { CARD.containsMatchIn(it) && (!OTHER_CARDS.containsMatchIn(it) || CODE.containsMatchIn(it)) }

    /** Whether [name] is a card's date or code, on a page that asks for a card. */
    fun isPartOfCard(name: String): Boolean = COMPANION.containsMatchIn(BuyingWords.plain(name))

    /** Whether [text] is a card number itself, by the check digit such a number has. */
    fun isNumber(text: String): Boolean = NUMBER.findAll(text).any { found ->
        val digits = found.value.filter(Char::isDigit).map(Char::digitToInt)
        digits.size in 13..19 && digits.distinct().size > 1 && digits.reversed().mapIndexed { at, digit -> if (at % 2 == 0) digit else (digit * 2).let { if (it > 9) it - 9 else it } }.sum() % 10 == 0
    }

    private val NUMBER = Regex("(?<!\\d)\\d(?:[ -]?\\d){12,18}(?!\\d)")
}
