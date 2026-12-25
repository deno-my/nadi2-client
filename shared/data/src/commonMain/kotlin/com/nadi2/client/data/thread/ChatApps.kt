package com.nadi2.client.data.thread

private val TRANSPORTS = setOf("iMessage", "SMS", "RCS")
private val TELEGRAM_BOT = Regex("^telegram-(.+)$")
private val PHOTON_PROJECT = Regex("^photon-(.+)$")

/** The chat app a provider id names, as people know it. One that reaches several networks names the message's own [transport]. */
fun chatAppName(provider: String, transport: String? = null): String {
    if (transport in TRANSPORTS) return transport!!
    TELEGRAM_BOT.matchEntire(provider)?.let { return "Telegram (${it.groupValues[1]})" }
    PHOTON_PROJECT.matchEntire(provider)?.let { return "iMessage (${it.groupValues[1]})" }
    return when (provider) {
        "sendblue", "linq" -> "iMessage"
        "linq-whatsapp", "whatsapp" -> "WhatsApp"
        "slack" -> "Slack"
        "telegram" -> "Telegram"
        "lark" -> "Feishu"
        "photon" -> "iMessage (Photon)"
        "teams" -> "Microsoft Teams"
        else -> provider.replaceFirstChar(Char::uppercaseChar)
    }
}
