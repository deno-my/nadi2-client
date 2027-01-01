package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * What the app does only on a server that can: each needs a route that older servers do not have.
 * [path] is the route as the server's own description (`GET /openapi.json`) writes it.
 */
enum class ServerRoute(
    val method: String,
    val path: String,
    /** What the server must also say it takes there, where an older one has the route without it. */
    val field: String? = null,
) {
    CREATE_SPACE("POST", "/spaces"),

    /** A server with it also deletes a space and chooses what one can use. */
    RENAME_SPACE("POST", "/spaces/{spaceId}"),

    /** A server with it also says who sent an invitation to an organization. */
    PREVIEW_INVITE("POST", "/space-invites/preview"),

    /** Puts one plugin in all of the person's spaces, or in exactly the chosen ones. */
    PLACE_PLUGIN("POST", "/space-items/set"),
    CREATE_SECTION("POST", "/bot-sections"),
    RENAME_SECTION("POST", "/bot-sections/{sectionId}"),
    REMOVE_SECTION("POST", "/bot-sections/{sectionId}/remove"),
    DUPLICATE_BOT("POST", "/bots/{botId}/duplicate"),
    BOT_TEMPLATES("GET", "/bot-templates"),
    CREATE_GROUP("POST", "/groups"),

    /** A group's name, its bots and whether it is pinned. */
    CHANGE_GROUP("POST", "/groups/{groupId}"),
    REMOVE_GROUP("POST", "/groups/{groupId}/remove"),
    REMOVE_BOT("POST", "/bots/{botId}/remove"),
    CLEAR_CHAT("POST", "/thread/clear"),
    EXPORT_CHAT("GET", "/thread/export"),
    READ_PAGE("GET", "/pages/{pageId}"),
    FIRST_BOT("POST", "/onboarding/first-bot"),
    USE_CREDIT("POST", "/onboarding/use-credit"),
    DECIDE_LATER("POST", "/onboarding/skip-ai"),
    PLAN("GET", "/billing/plan"),
    REFRESH_PLAN("POST", "/billing/refresh"),
    START_FREE("POST", "/billing/start-free"),
    CHECKOUT("POST", "/billing/checkout"),
    STORE_PURCHASE("POST", "/billing/store-purchase"),
    ADD_CREDIT("POST", "/billing/credit"),
    BILLING_PORTAL("POST", "/billing/portal"),
    SWITCH_PLAN("POST", "/billing/switch"),
    CANCEL_PLAN("POST", "/billing/cancel"),
    CREDIT_USAGE("GET", "/usage/credit"),

    /** A server with it also takes credit at the plan's payment page. */
    END_TRIAL("POST", "/billing/end-trial"),
    INVITATIONS("GET", "/invitations"),

    /** A server with it takes every change of the affiliate page, too. */
    AFFILIATE("GET", "/affiliate"),
    REDEEM("POST", "/billing/redeem"),
    CHECKLIST("GET", "/onboarding/checklist"),
    AVATAR_DESIGNER("GET", "/bots/avatar-designer"),
    REACT("POST", "/thread/react"),
    PINS("GET", "/thread/pins"),
    STOP_HELPER("POST", "/thread/stop-helper"),
    APPS_CATALOG("GET", "/apps/catalog"),
    MODEL_ROLES("GET", "/models/roles/{role}/options"),
    SKILLS("GET", "/skills"),
    SIDE_CHATS("POST", "/thread/side-chats"),
    CURATED_SKILLS("GET", "/skills/curated"),
    SKILL_DRAFTS("POST", "/skill-drafts/{skillId}"),
    CARD_SIGN_IN("POST", "/bots/{botId}/apps/{serverId}/sign-in"),
    LINK_SITE("GET", "/trusted-sites/site"),
    SPEAK("POST", "/voice/speak"),
    COMPUTER_ANSWER("POST", "/bots/{botId}/computer/release"),

    /** A server with it also takes a bot's other switches and its tools from an app. */
    BOT_SWITCHES("POST", "/bots/{botId}/computer/mode"),
    MEMORY("GET", "/memory"),
    APPROVAL_RULES("GET", "/approvals/rules"),

    /** Saves a rule from an approval card and allows the card. A server with it also drafts the rule. */
    RULE_FROM_CARD("POST", "/approvals/rules/save-and-allow"),
    VAULT("GET", "/vault"),
    ACTIVITY_LOG("GET", "/audit-events"),
    TRANSCRIBE("POST", "/voice/transcribe"),

    /** A transcript goes to one chat only. An older server drops the field that names it, and refuses every transcript. */
    SEND_TRANSCRIPT("POST", "/thread/send", field = "expectedThreadId"),

    /** A connected app's card runs a reading tool of its own app through it. */
    CALL_CARD_TOOL("POST", "/thread/app-card/call-tool"),

    /** A server with it takes things picked on the screen with a message. */
    POINT_AND_ASK("POST", "/thread/send", field = "pointSources"),
    VOICE_SETTINGS("GET", "/voice/settings"),

    /** A server with it takes this app's own computer for the bots to use. */
    PAIR_COMPUTER("POST", "/devices/pair"),

    // Round 3. No server has these yet; the app and the server take their paths from here.

    // Chat and files
    SKIP_IMAGE("POST", "/thread/skip-image"),
    MARK_UP_IMAGE("POST", "/artifacts/{artifactId}/mark-up"),

    /** Several files at once. */
    REMOVE_ARTIFACTS("POST", "/artifacts/remove"),

    /** A server with it also pins a page over the chats and takes it off. */
    SIDEBAR_PINS("GET", "/sidebar-pins"),

    /** Every card in a Space that waits for the person. */
    WAITING_CARDS("GET", "/waiting-cards"),

    /** What a team chat's run waits on. A server with it also takes the answer. */
    TEAM_CHAT_ASKS("GET", "/channels/conversations/{conversationId}/asks"),

    /** A server with it also names the bots a team chat can have, and forgets the chat. */
    TEAM_CHAT_SETTINGS("POST", "/channels/conversations/{conversationId}"),

    /** A server with it also takes what the person decides about one. */
    MEMORY_SUGGESTIONS("GET", "/bots/{botId}/memory-suggestions"),

    // Pages
    /** A server with it also renames and deletes a page. */
    PAGES("GET", "/pages"),
    SHARE_PAGE("POST", "/pages/{pageId}/visibility"),

    /** A server with it also pins a page to a chat. */
    CHAT_PAGES("GET", "/thread/pages"),
    ASK_FROM_PAGE("POST", "/pages/{pageId}/ask"),
    PAGE_ROUTINE("POST", "/pages/{pageId}/routine-action"),

    /** A page's live data. A server with it also tells when it changes. */
    PAGE_SOURCE("POST", "/pages/{pageId}/source"),
    PAGE_RECORDS("GET", "/pages/{pageId}/records"),

    /** Pages others shared for review. A server with it also takes comments and who may see a page. */
    PAGE_REVIEWS("GET", "/page-reviews"),
    REPLY_PAGE("POST", "/thread/reply-page"),
    SEND_WITH_ROUTINES("POST", "/thread/send-with-routines"),

    // Computers
    /** A server with it also starts and stops a bot's computer. */
    COMPUTER_STATUS("GET", "/bots/{botId}/computer"),

    /** The live screen. */
    COMPUTER_SCREEN("POST", "/bots/{botId}/computer/screen"),

    /** A server with it also takes keys and clicks. */
    COMPUTER_CONTROL("POST", "/bots/{botId}/computer/takeover"),
    COMPUTER_KEEP_AWAKE("POST", "/bots/{botId}/computer/keep-awake"),
    COMPUTER_RESTART("POST", "/bots/{botId}/computer/restart"),

    /** Goes back to the last saved files. */
    COMPUTER_RESTORE("POST", "/bots/{botId}/computer/reset"),

    /** Deletes the computer and its saves, and starts an empty one. */
    ERASE_COMPUTER("POST", "/bots/{botId}/computer/erase"),
    COMPUTER_UPDATE("POST", "/bots/{botId}/computer/update"),

    /** A space's hosted computers. A server with it also resizes one and deletes its files. */
    CLOUD_COMPUTERS("GET", "/spaces/{spaceId}/computers"),
    COMPUTER_SIZE("GET", "/computer-size"),

    /** The person's own computers. A server with it also removes one and makes one the default. */
    PAIRED_DEVICES("GET", "/devices"),

    /** Which bots may use one of them. A server with it also saves the choice for a bot. */
    DEVICE_BOT_ACCESS("GET", "/devices/{deviceId}/bots"),

    // Spaces and organizations
    REMOVE_SPACE_MEMBER("POST", "/spaces/{spaceId}/members/{userId}/remove"),
    LEAVE_SPACE("POST", "/spaces/{spaceId}/leave"),
    SPACE_ENROLLMENT("POST", "/spaces/{spaceId}/enrollment"),

    /** A server with it also saves the rules. */
    SPACE_POLICY("GET", "/space-policy"),

    /** Who can use or edit a bot. A server with it also saves that. */
    BOT_ACCESS("GET", "/bots/{botId}/access"),
    MUTE_MEMBER("POST", "/groups/{groupId}/members/{userId}/mute"),

    /** A server with it also renames and deletes an organization. */
    CREATE_ORGANIZATION("POST", "/organizations"),

    /** A server with it also changes roles, removes a member and invites people. */
    ORGANIZATION_MEMBERS("GET", "/organizations/{organizationId}/members"),
    MEMBER_BUDGET("POST", "/organizations/{organizationId}/members/{userId}/budget"),
    ORGANIZATION_DOMAINS("POST", "/organizations/{organizationId}/domains"),
    ORGANIZATION_VAULT("GET", "/organizations/{organizationId}/vault"),
    ORGANIZATION_APPS("GET", "/organizations/{organizationId}/apps"),
    STORAGE_USAGE("GET", "/storage-usage"),

    // The phone and the Mac themselves
    /** What a bot asks of the device's own calendar and apps. A server with it also takes the answer. */
    DEVICE_REQUESTS("GET", "/thread/device-requests"),

    /** Keeps the phone's live card of the bots at work up to date. */
    FOLLOW_WORK("POST", "/notifications/work-activity"),

    /** Starts that card when the bots get to work from elsewhere. */
    START_WORK_CARDS("POST", "/notifications/work-activity/starts"),

    // Calls
    /**
     * The one-time ticket for the line of a call. A server with it also ends a call and follows it up.
     * The ticket at `/voice/live/ticket` is for showing a bot the screen, and says nothing about calls.
     */
    CALL_BOT("POST", "/calls/ticket"),

    /** This device's address for the calls of bots. A server with it also takes the answer to one, or that it is declined. */
    CALL_PUSH("POST", "/calls/devices"),

    // Boards
    /** A server with it also gives a board's items and what they are linked with. */
    BOARDS("GET", "/collections"),

    /** A server with it also changes and deletes boards and their items, and pins a board. */
    MAKE_BOARD("POST", "/collections"),

    // Import
    /** A server with it also makes the bots, and says what is left to set up. */
    IMPORT_BOTS("POST", "/bots/import/preview"),
}

/** The routes this server has, or null when it could not be asked. A server with no description has none of them. */
suspend fun serverRoutes(transport: AppApiTransport): Set<ServerRoute>? =
    when (val spec = transport.get("/openapi.json", emptyList(), JsonObject.serializer())) {
        is Nadi2Result.Success -> {
            val paths = spec.value["paths"] as? JsonObject
            ServerRoute.entries.filterTo(mutableSetOf()) { route ->
                val described = (paths?.get(route.path) as? JsonObject)?.get(route.method.lowercase())
                described != null && (route.field == null || described.takes(route.field))
            }
        }
        is Nadi2Result.Failure -> if (spec.error is Nadi2Error.Http) emptySet() else null
    }

private fun JsonElement.takes(field: String): Boolean = listOf("requestBody", "content", "application/json", "schema", "properties", field)
    .fold(this as JsonElement?) { at, name -> (at as? JsonObject)?.get(name) } != null
