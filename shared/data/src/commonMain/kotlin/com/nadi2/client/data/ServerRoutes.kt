package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.json.JsonObject

/**
 * What the app does only on a server that can: each needs a route that older servers do not have.
 * [path] is the route as the server's own description (`GET /openapi.json`) writes it.
 */
enum class ServerRoute(val method: String, val path: String) {
    CREATE_SPACE("POST", "/spaces"),

    /** A server with it also deletes a space and chooses what one can use. */
    RENAME_SPACE("POST", "/spaces/{spaceId}"),

    /** A server with it also says who sent an invitation to an organization. */
    PREVIEW_INVITE("POST", "/space-invites/preview"),
    CREATE_SECTION("POST", "/bot-sections"),
    RENAME_SECTION("POST", "/bot-sections/{sectionId}"),
    REMOVE_SECTION("POST", "/bot-sections/{sectionId}/remove"),
    DUPLICATE_BOT("POST", "/bots/{botId}/duplicate"),
    BOT_TEMPLATES("GET", "/bot-templates"),
    REMOVE_BOT("POST", "/bots/{botId}/remove"),
    CLEAR_CHAT("POST", "/thread/clear"),
    EXPORT_CHAT("GET", "/thread/export"),
    READ_PAGE("GET", "/pages/{pageId}"),
    SURVEY("POST", "/onboarding/survey"),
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
    REFERRAL("GET", "/billing/referral"),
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
    VAULT("GET", "/vault"),
    ACTIVITY_LOG("GET", "/audit-events"),
    TRANSCRIBE("POST", "/voice/transcribe"),
    VOICE_SETTINGS("GET", "/voice/settings"),

    /** A server with it takes this app's own computer for the bots to use. */
    PAIR_COMPUTER("POST", "/devices/pair"),
}

/** The routes this server has, or null when it could not be asked. A server with no description has none of them. */
suspend fun serverRoutes(transport: AppApiTransport): Set<ServerRoute>? =
    when (val spec = transport.get("/openapi.json", emptyList(), JsonObject.serializer())) {
        is Nadi2Result.Success -> {
            val paths = spec.value["paths"] as? JsonObject
            ServerRoute.entries.filterTo(mutableSetOf()) { (paths?.get(it.path) as? JsonObject)?.containsKey(it.method.lowercase()) == true }
        }
        is Nadi2Result.Failure -> if (spec.error is Nadi2Error.Http) emptySet() else null
    }
