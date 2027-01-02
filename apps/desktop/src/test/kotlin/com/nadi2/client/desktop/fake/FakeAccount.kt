package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * The account of [FakeNadi2Server]: how it signs in, what a new one still has to do, and its plan.
 * It answers the routes the app asks the real server for, some of which that one does not have
 * yet. Any password signs in but "wrong".
 */
class FakeAccount(
    var needsModel: Boolean = false,
    var billing: Boolean = false,
    var credits: Boolean = true,
    var verified: Boolean = true,
    var timeZone: String? = java.util.TimeZone.getDefault().id,
    /** Whether making an account first asks for the email to be verified. */
    var verifyFirst: Boolean = false,
    /** Whether the paid plan has been paid for, as the server would hear from the payment page. */
    var paid: Boolean = false,
    var firstBotFails: Boolean = false,
    /** Its plan as `GET /billing/plan` answers it, which also gives it credit and a history of it; null for one without any. */
    var planWithCredit: String? = null,
    /** What `/usage/limits` answers, in place of the plan's own. */
    var limits: String? = null,
    /** What is left of all its credit, when that is not what the plan's sources add up to. */
    private val balance: Double? = null,
    /** The person's picture, as a `data:` address. */
    var image: String? = null,
    /** What its first organization is called. */
    var organizationName: String = "Aina",
    /** It is in two organizations, whose chats it reads together. */
    var unifiedInbox: Boolean = false,
    /** Personal is in one organization and the other spaces in a second, shown one at a time. */
    var twoOrganizations: Boolean = false,
    /** It is new, with its first things to do. */
    var firstSteps: Boolean = false,
    /** The server also takes an emailed code or a passkey. */
    var newWaysIn: Boolean = false,
    var offersPasskey: Boolean = false,
    /** The organization whose sign-in is the only one it has. */
    var sso: String? = null,
    /** Who is there was confirmed. */
    var known: Boolean = false,
    /** Its affiliate program; null where there is none. */
    var affiliate: FakeAffiliate? = null,
    /** For how many days a new account can add a referral code; null where the server takes none. */
    var referralCodeDays: Int? = null,
) {
    private var plan = "none"

    class Answer(val status: Int, val body: String)

    fun answer(method: String, path: String, body: JsonObject): Answer? = affiliate?.answer(path) ?: when (path) {
        "/api/app/auth/options" -> ok("""{"password":true,"signUp":true,"passwordReset":true,"resetUrl":"https://nadi.example/reset-password","apple":true,"googleClientId":"made-up","emailCode":$newWaysIn,"passkeys":$newWaysIn,"referralCode":${referralCodeDays?.let { """{"windowDays":$it}""" }}}""")
        "/api/app/auth/sign-in/email" -> if (body.text("password") == "wrong") Answer(401, """{"code":"INVALID_EMAIL_OR_PASSWORD","status":401,"message":"Invalid email or password"}""") else signedIn()
        "/api/app/auth/sign-up/email" -> {
            needsModel = true
            if (verifyFirst) ok("""{"verificationRequired":true}""") else signedIn()
        }
        "/api/app/auth/code" -> ok("""{"ok":true}""")
        "/api/app/auth/sign-in/code" -> if (body.text("code") == "000000") Answer(400, """{"code":"INVALID_OTP","status":400,"message":"Invalid OTP"}""") else signedIn()
        "/api/app/auth/sign-in/apple", "/api/app/auth/sign-in/google" -> signedIn()
        "/api/auth/request-password-reset", "/api/auth/send-verification-email", "/api/auth/verify-email" -> ok("""{"status":true}""")
        "/api/app/onboarding/use-credit", "/api/app/onboarding/skip-ai" -> {
            needsModel = false
            ok("""{"ok":true}""")
        }
        "/api/app/onboarding/first-bot" -> if (firstBotFails) Answer(503, """{"code":"UNAVAILABLE","status":503,"message":"Not now"}""") else ok("""{"botId":"${FakeBots.NADI}"}""")
        "/api/app/billing/plan" -> ok(planJson())
        "/api/app/billing/redeem" -> if (verified) ok("""{"creditCents":1000}""") else Answer(403, """{"code":"CREDIT_CODE_EMAIL_UNVERIFIED","status":403,"message":"Verify your email address first"}""")
        "/api/app/onboarding/checklist" -> ok("""{"eligible":$firstSteps,"steps":[{"id":"first_message","completed":true},{"id":"connect_app","completed":false},{"id":"create_routine","completed":false},{"id":"second_bot","completed":false}]}""")
        "/api/app/account/security" -> ok("""{"hasPassword":${sso == null},"passwordChangeEnabled":true,"linkedProviderIds":["credential"],"emailDeletion":${sso == null},"passkeys":true,"addPasskeys":true,"offerPasskey":$offersPasskey,"ssoLinked":${sso != null},"sso":${sso?.let { """{"name":"$it"}""" }}}""")
        "/api/app/account/confirm" -> {
            known = true
            ok("""{"ok":true}""")
        }
        "/api/app/api-keys" -> when {
            method == "GET" -> ok("""[{"id":"k1","name":"Home server","start":"nk_7fQ2","createdAt":"2026-12-01T04:00:00.000Z","lastUsedAt":"${Clock.System.now() - 2.hours}"},{"id":"k2","name":"Backup script","start":"nk_b81x","createdAt":"2026-12-01T04:00:00.000Z","lastUsedAt":null}]""")
            !known -> Answer(403, """{"code":"IDENTITY_CONFIRMATION_REQUIRED","status":403,"message":"Confirm it's you"}""")
            else -> ok("""{"key":"nk_7fQ2vd90LmXaMadeUpKeyForAPicture"}""")
        }
        "/api/app/account/passkeys" -> ok(if (offersPasskey) "[]" else """[{"id":"p1","name":"Aina's iPhone","createdAt":"2026-11-03T04:00:00Z"},{"id":"p2","name":"MacBook Air","createdAt":"2026-08-21T04:00:00Z"}]""")
        "/api/app/trusted-sites/site" -> ok("""{"site":"penanghotels.example","trusted":false}""")
        "/api/app/trusted-sites" -> ok("""["docs.example.com","maps.example.com"]""")
        "/api/app/mcp-clients" -> ok("""[{"id":"m1","label":"Claude Code"}]""")
        "/api/app/bots/avatar-designer" -> ok("""{"available":true,"canCreateDesigner":true}""")
        "/api/app/billing/status" -> planWithCredit?.let { ok(FakeCredit.balance(balance ?: FakeCredit.leftOf(it))) }
        "/api/app/usage/credit" -> planWithCredit?.let { ok(FakeCredit.PAGE) }
        "/api/app/usage/credit/calls" -> ok(FakeCredit.CALLS)
        "/api/app/usage" -> planWithCredit?.let { ok(FakeCredit.USAGE) }
        "/api/app/usage/limits" -> ok(limits ?: if (planWithCredit == null) "[]" else FakeCredit.LIMITS)
        "/api/app/billing/refresh" -> {
            if (paid) plan = "active"
            ok(planJson())
        }
        "/api/app/billing/start-free" -> {
            plan = "free"
            ok(planJson())
        }
        "/api/app/billing/checkout" -> ok("""{"url":"https://pay.example.test/session"}""")
        "/api/app/billing/store-account" -> ok("""{"appAccountToken":"6f1c3f0e-6a1e-4d0c-9a5e-2f1d6d0f7a11"}""")
        "/api/app/billing/store-purchase" -> {
            plan = "active"
            ok(planJson())
        }
        "/api/app/invitations/i1" -> ok("""{"organizationName":"Mei's bakery","inviterName":"Mei Tan"}""")
        "/api/app/organizations" -> ok("""{"activeOrganizationId":"o1","organizations":[${organization("o1", organizationName, "personal")}${if (unifiedInbox || twoOrganizations) "," + organization("o2", "Acme", "work", unread = true) else ""}]}""")
        "/api/app/me/preferences" -> {
            body.text("timezone")?.let { timeZone = it }
            ok(meJson())
        }
        "/api/app/me" -> if (method == "GET") ok(meJson()) else null
        else -> null
    }

    private fun organization(id: String, name: String, space: String, unread: Boolean = false) = """{"id":"$id","name":"$name","defaultSpaceId":"$space","spaceIds":["$space"],"canManage":true,"role":"owner","memberCount":1,"hasUnread":$unread}"""

    private fun ok(body: String) = Answer(200, body)

    private fun signedIn() = ok("""{"token":"${FakeNadi2Server.TOKEN}","expiresAt":"2036-01-01T00:00:00Z"}""")

    private fun planJson() = (if (affiliate == null) plainPlan() else plainPlan().trimEnd().removeSuffix("}") + ""","affiliate":true}""")

    private fun plainPlan() = planWithCredit ?:
        """{"access":${plan != "none"},"state":"$plan","canManage":true,"freePlanOffered":true,"subscriptionPrices":{"month":500,"year":5000},"modelChoicePending":$needsModel,"storePurchasesEnabled":true}"""

    private fun meJson() = """{"userId":"u1","email":"aina@example.com","emailVerified":$verified,"name":"Aina Rahman","image":${image?.let { "\"$it\"" }},"spaceId":"personal","chatPreferences":{"notificationSounds":true,"unifiedInbox":$unifiedInbox,"openLinksWithoutPrompt":false,"shortReplies":true},
        "needsModel":$needsModel,"modelCreditsEnabled":$credits,"timezone":${timeZone?.let { "\"$it\"" }},
        "ticketBoardEnabled":false,"canChooseHostComputer":false,"sandboxProvider":"none",
        "avatarStyle":"organic","billingEnabled":$billing,"defaultProvider":"anthropic","defaultModel":"claude-sonnet-5-5"}"""

    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    companion object {
        /** Someone who has just made an account on a server that sells plans. */
        fun new() = FakeAccount(needsModel = true, billing = true)
    }
}
