package com.nadi2.client.data.bots

import kotlinx.serialization.Serializable

/** The instructions as they were until a change, with when and why ([reason]) it was made. */
@Serializable
data class InstructionVersion(val id: String, val instructions: String, val reason: String, val createdAt: String)

/** What a bot may do and how it works, as `GET /bots/{botId}` says it. Null is what the server does not say. */
@Serializable
data class BotSettings(
    /** The person may change the bot. */
    val canEdit: Boolean = true,
    /** `space` when everyone in the space can reach the bot, `selected` when only some can. */
    val access: String? = null,
    /** The person may choose who can use the bot. */
    val canManageAccess: Boolean = false,
    val computerMode: String? = null,
    val autoSpeak: Boolean? = null,
    /** The voice it speaks in; null for the account's. */
    val voiceId: String? = null,
    val dailyCheckIns: Boolean? = null,
    val replyMode: String? = null,
    val fleetManagement: Boolean? = null,
    val crossSpaceCommunication: Boolean? = null,
    val conversationMode: String? = null,
    val canChangeConversationMode: Boolean = false,
    val meetingVoiceAvailable: Boolean? = null,
    val speakInInternalMeetings: Boolean? = null,
    val speakInExternalMeetings: Boolean? = null,
    /** What is off, as the server keeps it; [toolsOff] are the tools in it. */
    val disabledBuiltinTools: List<String>? = null,
    /** Its instructions as they were, newest first. */
    val instructionHistory: List<InstructionVersion> = emptyList(),
) {
    val privateChats: Boolean get() = conversationMode == PRIVATE

    /** It may work on the computers the person has paired; null when the server does not say what is off. */
    val usesOwnersComputer: Boolean? get() = disabledBuiltinTools?.let { "user_computer_shell" !in it }

    /** Whether [switch] is on, or null when the server does not say. */
    fun isOn(switch: BotSwitch): Boolean? = when (switch) {
        BotSwitch.OWN_COMPUTER -> computerMode?.let { it == DEDICATED }
        BotSwitch.CHECK_INS -> dailyCheckIns
        BotSwitch.SHORT_TEXTS -> replyMode?.let { it == MESSAGES }
        BotSwitch.READ_ALOUD -> autoSpeak
        BotSwitch.OTHER_BOTS -> fleetManagement
        BotSwitch.CROSS_SPACE -> crossSpaceCommunication
        BotSwitch.INTERNAL_MEETINGS -> speakInInternalMeetings ?: false
        BotSwitch.EXTERNAL_MEETINGS -> speakInExternalMeetings ?: false
    }

    fun with(switch: BotSwitch, on: Boolean): BotSettings = when (switch) {
        BotSwitch.OWN_COMPUTER -> copy(computerMode = if (on) DEDICATED else TEAM)
        BotSwitch.CHECK_INS -> copy(dailyCheckIns = on)
        BotSwitch.SHORT_TEXTS -> copy(replyMode = if (on) MESSAGES else CHAT)
        BotSwitch.READ_ALOUD -> copy(autoSpeak = on)
        BotSwitch.OTHER_BOTS -> copy(fleetManagement = on)
        BotSwitch.CROSS_SPACE -> copy(crossSpaceCommunication = on)
        BotSwitch.INTERNAL_MEETINGS -> copy(speakInInternalMeetings = on)
        BotSwitch.EXTERNAL_MEETINGS -> copy(speakInExternalMeetings = on)
    }

    fun withPrivateChats(on: Boolean): BotSettings = copy(conversationMode = if (on) PRIVATE else SHARED)

    internal companion object {
        const val DEDICATED = "dedicated"
        const val TEAM = "team"
        const val MESSAGES = "messages"
        const val CHAT = "chat"
        const val PRIVATE = "private"
        const val SHARED = "shared"
    }
}

/** The switches of a bot's profile, besides its notifications. */
enum class BotSwitch(
    /** Only a server with [com.nadi2.client.data.ServerRoute.BOT_SWITCHES] saves it for an app. */
    val recent: Boolean,
) {
    /** A computer of its own, rather than the one the space's bots share. */
    OWN_COMPUTER(recent = true),

    /** It looks at its unfinished work once a day. */
    CHECK_INS(recent = false),

    /** It answers in a few short messages rather than one long one. */
    SHORT_TEXTS(recent = false),
    READ_ALOUD(recent = true),
    OTHER_BOTS(recent = true),
    CROSS_SPACE(recent = true),
    INTERNAL_MEETINGS(recent = true),
    EXTERNAL_MEETINGS(recent = true),
}

/** One switch of a bot, moved. */
data class SwitchChange(val switch: BotSwitch, val on: Boolean)
