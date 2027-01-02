package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AffiliatePage
import com.nadi2.client.data.affiliate.AffiliatePayout
import com.nadi2.client.data.affiliate.AffiliateRefusal
import com.nadi2.client.data.affiliate.AppApiAffiliate
import com.nadi2.client.data.affiliate.BankAccount
import com.nadi2.client.data.affiliate.DUITNOW
import com.nadi2.client.data.affiliate.refusal
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.billing.creditBalance
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * Settings, Affiliate, against a real server that runs on this computer: what people really pay there is
 * earned, converted and cashed out. Skipped unless NADI2_TEST_SERVER is set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealAffiliateTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")

    /** The same server and database with the program switched off. */
    private val without = System.getenv("NADI2_TEST_SERVER_WITHOUT_AFFILIATE")
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val password = "test-${UUID.randomUUID()}"

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", !address.isNullOrBlank())
        for (server in listOfNotNull(address, checkNotNull(control) { "NADI2_TEST_SERVER_CONTROL is not set" }, without)) check(URI(server).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private fun Nadi2Result<*>.refused(): String? = (this as? Nadi2Result.Failure)?.error?.refusal

    private fun ask(operation: String, vararg with: Pair<String, Any>): JsonObject {
        val body = buildJsonObject { for ((name, value) in with) put(name, if (value is Number) JsonPrimitive(value) else JsonPrimitive(value.toString())) }
        val answer = http.send(HttpRequest.newBuilder(URI("$control/$operation")).POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString())
        check(answer.statusCode() == 200) { "$operation: ${answer.body()}" }
        return Json.parseToJsonElement(answer.body()).jsonObject
    }

    private fun session(at: String = address!!) = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(at))

    /** A person with an organization of their own, signed in on one device. */
    private inner class Person(val email: String, val session: SessionManager) {
        val api = AppApiAffiliate(session.appTransport())
        fun overview() = runBlocking { api.overview().value() }
        fun credit(): Long = runBlocking { (session.appTransport().creditBalance().value().balanceUsd!! * 100).roundToLong() }
        fun rows() = ask("rows", "email" to email)

        /** Pays for a plan from checkout to the payment company's message, and has the server record it. */
        fun pays(plan: String) = ask("pay", "email" to email, "password" to password, "kind" to "plan", "plan" to plan)
        fun topsUp(cents: Long) = ask("pay", "email" to email, "password" to password, "kind" to "topup", "amountCents" to cents)

        /** What they earned was paid [days] days earlier than it was. */
        fun age(days: Int) = ask("age", "email" to email, "days" to days)
        fun settle(payout: AffiliatePayout, status: String, vararg with: Pair<String, Any>) = ask("settle", "id" to payout.id, "status" to status, *with)
        fun convert(cents: Long, request: String = UUID.randomUUID().toString()) = runBlocking { api.convert(cents, request) }
        fun cashOut(cents: Long, request: String = UUID.randomUUID().toString(), to: BankAccount = maybank) = runBlocking { api.cashOut(cents, request, to) }
    }

    private val maybank = BankAccount("maybank", "Test Member", "0012345678")

    private fun JsonObject.text(name: String) = getValue(name).takeUnless { it is JsonNull }?.jsonPrimitive?.content
    private fun JsonObject.number(name: String) = getValue(name).jsonPrimitive.long
    private fun JsonObject.list(name: String): JsonArray = getValue(name).jsonArray

    private fun address(name: String) = "affiliate-${name.lowercase()}-${UUID.randomUUID()}@example.test"

    private fun person(name: String, code: String? = null): Person = runBlocking {
        val email = address(name)
        val session = session()
        var made = session.signUp(name, email, password)
        // The server takes only so many sign-ups and sign-ins a minute from one computer.
        for (wait in 1..14) if (((made as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status == 429) {
            delay(5_000)
            made = session.signUp(name, email, password)
        }
        made.value()
        Person(email, session).also { new -> code?.let { new.api.addCode(it).value() } }
    }

    /** A referrer with the 15% of these plans, past the days it is on hold. */
    private fun earner(vararg plans: String): Person = person("Aina").also { aina ->
        val code = aina.overview().code
        for (plan in plans) person("Farid", code).pays(plan)
        aina.age(days = 46)
    }

    private fun Person.open(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, at: SessionManager = session, test: ComposeUiTest.() -> Unit) {
        val size = if (form == Nadi2FormFactor.DESKTOP) DpSize(1280.dp, 1000.dp) else DpSize(402.dp, 874.dp)
        runDesktopComposeUiTest(size.width.value.toInt(), size.height.value.toInt()) {
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                    Box(Modifier.requiredSize(size)) { HomeScreen(at, at.state.value as SessionState.SignedIn, initialDestination = Destination.SETTINGS) }
                }
            }
            test()
        }
    }

    private fun Person.page(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) = open(form) {
        press("Affiliate")
        see("Earn 15% of plan payments and 5% of credit top-ups for 12 months, from each person you invite.")
        test()
    }

    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed-${what.filter { it.isLetterOrDigit() || it == ' ' }.take(60)}") }.getOrThrow()
    private fun ComposeUiTest.see(text: String) = until("\"$text\" shows") { shows(text) }
    private fun ComposeUiTest.seePart(text: String) = until("\"$text\" shows") { has(text) }
    private fun ComposeUiTest.has(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.count(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size

    private fun ComposeUiTest.press(words: String) {
        val button = (hasText(words) or hasContentDescription(words)) and hasClickAction()
        until("\"$words\" can be pressed") { onAllNodes(button and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(button).onLast().run {
            try { performScrollTo() } catch (_: AssertionError) { }
            performClick()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.type(field: String, text: String) {
        val box = hasSetTextAction() and hasContentDescription(field)
        until("the field $field") { onAllNodes(box).fetchSemanticsNodes().isNotEmpty() }
        onNode(box).run {
            try { performScrollTo() } catch (_: AssertionError) { }
            performTextReplacement(text)
        }
        waitForIdle()
    }

    private fun ComposeUiTest.canPress(words: String) = onAllNodes(hasText(words) and hasClickAction()).onLast().fetchSemanticsNode().let { isEnabled().matches(it) }

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }

    /** Signs up on the app's own form, as a person does. */
    private fun signUp(name: String, code: String, then: ComposeUiTest.(Person) -> Unit) = runDesktopComposeUiTest(1024, 1000) {
        val session = session()
        val email = address(name)
        setContent { Nadi2App(session, browserSignInAvailable = false) }
        press("Sign up")
        see("You can also add a code within 7 days of signing up.")
        type("Name", name)
        type("Email", email)
        type("Password", password)
        type("Referral code (optional)", code)
        press("Create account")
        until("signed in") { session.state.value is SessionState.SignedIn }
        then(Person(email, session))
    }

    @Test
    fun aCodeTypedWhileSigningUpLinksThePerson() {
        val aina = person("Aina")
        val code = aina.overview().code
        assertNotNull(aina.overview().addCodeUntil)
        // As people type it: the server keeps small letters.
        signUp("Farid", " ${code.uppercase()} ") { farid ->
            see("Referral code added")
            shot("signup-code-added")
            assertEquals(aina.rows().text("organizationId"), farid.rows().text("referredBy"))
            assertNull(farid.overview().addCodeUntil)
        }
        val referral = runBlocking { aina.api.referrals().value() }.items.single()
        assertEquals("fa****", referral.name)
        assertNull(referral.plan)
    }

    @Test
    fun aWrongCodeNeverBlocksSigningUp() {
        for ((code, why) in listOf("nobody99" to "That code isn’t valid. Check it.", "no!" to "A code has 4 to 20 letters or numbers.")) signUp("Mei", code) { mei ->
            see("Your referral code wasn’t added")
            see(why)
            see("Your account is ready all the same. You can add a code within 7 days of signing up: open Settings, then Affiliate.")
            shot("signup-code-refused-${code.filter { it.isLetter() }}")
            press("OK")
            assertNull(mei.rows().text("referredBy"))
            // The right one can still be added.
            val code = person("Aina").overview().code
            runBlocking { mei.api.addCode(code).value() }
            assertNotNull(mei.rows().text("referredBy"))
        }
    }

    @Test
    fun aPaymentEarnsItsShareOnHoldFirstAndThenAvailable() {
        val aina = person("Aina")
        val terms = aina.overview()
        assertEquals(listOf(1500, 500, 12, 45), listOf(terms.terms.planRateBps, terms.terms.topupRateBps, terms.terms.earningMonths, terms.holdDays))
        aina.page { see("Each earning is on hold for 45 days.") }
        val farid = person("Farid", terms.code)
        val mei = person("Mei", terms.code)
        assertEquals(2000, farid.pays("pro").number("amountCents"))
        assertEquals(10_000, mei.pays("max").number("amountCents"))
        farid.topsUp(1_000)

        val earned = runBlocking { aina.api.earnings().value() }.items
        assertEquals(listOf("topup" to 50L, "max" to 1_500L, "pro" to 300L), earned.map { (it.plan ?: it.kind) to it.amountCents })
        for (earning in earned) {
            assertEquals("on_hold", earning.status)
            assertEquals(45.days, earning.releasesAt!! - earning.paidAt)
        }
        aina.overview().run { assertEquals(0 to 1_850L, availableCents.toInt() to onHoldCents) }
        for (form in Nadi2FormFactor.entries) aina.page(form) {
            see("$18.50")
            seePart("Next: $3.00 on ")
            see("$0.00")
            see("You need $20 available to cash out, or $5 to convert to credit.")
            assertFalse(canPress("Cash out") || canPress("Convert to credit"))
            if (form == Nadi2FormFactor.TOUCH) press("Earnings")
            for (amount in listOf("$3.00", "$15.00", "$0.50")) seePart(amount)
            seePart("On hold until")
            shot("on-hold-$form")
        }

        // A day before the end it still is.
        aina.age(days = 44)
        assertEquals(0, aina.overview().availableCents)
        aina.age(days = 2)
        aina.overview().run { assertEquals(1_850L to 0L, availableCents to onHoldCents) }
        assertEquals(setOf("available"), runBlocking { aina.api.earnings().value() }.items.map { it.status }.toSet())
        aina.page {
            see("$18.50")
            assertTrue(canPress("Convert to credit"))
            assertFalse(canPress("Cash out"))
        }
    }

    @Test
    fun theCodeIsChosenAndATakenOneIsRefusedInPlainWords() {
        val taken = person("Mei").overview().code
        val aina = person("Aina")
        val first = aina.overview().code
        val chosen = "aina" + UUID.randomUUID().toString().filter { it.isLetterOrDigit() }.take(8)
        aina.page {
            press("Customize")
            type("Code", taken.uppercase())
            press("Save")
            see("That code is taken. Try another.")
            shot("code-taken")
            type("Code", chosen)
            press("Save")
            see("They can also enter the code $chosen when they sign up in the app.")
            shot("code-chosen")
        }
        assertEquals(chosen, aina.rows().text("code"))
        assertNotNull(aina.overview().codeChangeAt)
        assertEquals(AffiliateRefusal.CODE_CHANGED_RECENTLY, runBlocking { aina.api.setCode("another" + chosen.takeLast(6)) }.refused())
        // The old one keeps working, and nobody else gets it.
        assertEquals(aina.rows().text("organizationId"), person("Farid", first).rows().text("referredBy"))
        assertEquals(AffiliateRefusal.CODE_TAKEN, runBlocking { person("Jo").api.setCode(first) }.refused())
    }

    @Test
    fun convertingRaisesTheCreditByTheAmountAndATenthOnce() {
        for (form in Nadi2FormFactor.entries) {
            val aina = earner("max", "max")
            assertEquals(3_000, aina.overview().availableCents)
            val before = aina.credit()
            aina.page(form) {
                see("$30.00")
                press("Convert to credit")
                type("Amount", "4.99")
                see("The minimum is $5.")
                assertFalse(canPress("Convert"))
                type("Amount", "10.05")
                // A tenth, down to a whole cent.
                see("+$1.00")
                see("$11.05")
                shot("convert-$form")
                press("Convert")
                see("Converted to credit.")
                see("$19.95")
            }
            assertEquals(1_105, aina.credit() - before)
            assertEquals(1_105 * 10_000, aina.rows().number("creditMicros") - before * 10_000)

            assertEquals(AffiliateRefusal.BALANCE_TOO_LOW, aina.convert(499).refused())
            assertEquals(AffiliateRefusal.BALANCE_TOO_LOW, aina.convert(1_996).refused())
            // One request sent again, also at the same moment, counts once.
            val request = UUID.randomUUID().toString()
            val made = runBlocking { List(4) { async(Dispatchers.Default) { aina.api.convert(500, request).value().id } }.awaitAll() }
            assertEquals(made.first(), aina.convert(500, request).value().id)
            assertEquals(1, made.distinct().size)
            assertEquals(AffiliateRefusal.REQUEST_REUSED, aina.convert(600, request).refused())
            assertEquals(1_105 + 550, aina.credit() - before)
            assertEquals(1_495, aina.overview().availableCents)
            assertEquals(2, aina.rows().list("payouts").size)
        }
    }

    @Test
    fun cashingOutGoesToABankOrADuitNowIdOnce() {
        for (form in Nadi2FormFactor.entries) {
            val aina = earner("max", "max", "max", "max", "max", "max", "max")
            assertEquals(10_500, aina.overview().availableCents)
            aina.page(form) {
                see("$105.00")
                press("Cash out")
                type("Amount", "19.99")
                see("The minimum is $20.")
                type("Amount", "20")
                press("Choose your bank")
                type("Search banks", "mayb")
                press("Maybank")
                type("Account name", "Test Member")
                type("Account number", "0012345678")
                shot("cash-out-bank-$form")
                press("Cash out")
                see("Cash out requested.")
                see("$85.00")

                press("Cash out")
                type("Amount", "25.50")
                press("Choose your bank")
                press("DuitNow ID")
                type("Account name", "Test Member")
                type("DuitNow ID", "+60 12-345 6789")
                shot("cash-out-duitnow-$form")
                press("Cash out")
                see("$59.50")
                if (form == Nadi2FormFactor.TOUCH) press("Cashouts")
                until("both are processing") { count("Processing") >= 2 }
                seePart("Maybank, ends 5678")
                seePart("DuitNow ID ending in 6789")
                shot("cashouts-processing-$form")
            }
            val (duitnow, bank) = runBlocking { aina.api.payouts().value() }.items
            assertEquals(listOf("processing" to 2_550L, "processing" to 2_000L), listOf(duitnow, bank).map { it.status to it.amountCents })
            // What the admin is to send to is what was typed.
            val sent = mapOf(duitnow to "+60123456789", bank to "0012345678").map { (payout, account) ->
                aina.settle(payout, "paid", "sentMyrSen" to 9_000, "bankReference" to "TEST-${payout.number}").getValue("bankDetails").jsonObject.let {
                    assertEquals("Test Member", it.text("accountName"))
                    it.text("accountNumber") to account
                }
            }
            for ((kept, typed) in sent) assertEquals(typed, kept)

            val request = UUID.randomUUID().toString()
            val made = runBlocking { List(4) { async(Dispatchers.Default) { aina.api.cashOut(2_000, request, maybank).value().id } }.awaitAll() }
            assertEquals(1, made.distinct().size)
            assertEquals(made.first(), aina.cashOut(2_000, request).value().id)
            assertEquals(AffiliateRefusal.REQUEST_REUSED, aina.cashOut(2_000, request, BankAccount("maybank", "Test Member", "0012345679")).refused())
            assertEquals(AffiliateRefusal.BALANCE_TOO_LOW, aina.cashOut(1_999).refused())
            assertEquals(AffiliateRefusal.BALANCE_TOO_LOW, aina.cashOut(3_951).refused())
            assertEquals(AffiliateRefusal.ACCOUNT_INVALID, aina.cashOut(2_000, to = BankAccount("maybank", "Test Member", "1234567")).refused())
            assertEquals(AffiliateRefusal.ACCOUNT_INVALID, aina.cashOut(2_000, to = BankAccount(DUITNOW, "Test Member", "1234")).refused())
            assertEquals(AffiliateRefusal.BANK_UNSUPPORTED, aina.cashOut(2_000, to = BankAccount("no-bank", "Test Member", "0012345678")).refused())
            assertEquals(3_950, aina.overview().availableCents)
            assertEquals(3, aina.rows().list("payouts").size)
            assertFalse("0012345678" in aina.rows().toString())
        }
    }

    @Test
    fun aSettledCashOutIsPaidAndARejectedOneComesBack() {
        val aina = earner("max", "max", "max")
        val paid = aina.cashOut(2_000).value()
        val rejected = aina.cashOut(2_500, to = BankAccount(DUITNOW, "Test Member", "0123456789")).value()
        assertEquals(0, aina.overview().availableCents)
        aina.settle(paid, "paid", "sentMyrSen" to 9_000, "bankReference" to "TEST-1")
        aina.settle(rejected, "rejected", "reason" to "The name did not match")
        aina.overview().run { assertEquals(2_500L to 0L, availableCents to onHoldCents) }
        assertEquals(listOf("rejected", "paid"), runBlocking { aina.api.payouts().value() }.items.map { it.status })
        for (form in Nadi2FormFactor.entries) aina.page(form) {
            see("$25.00")
            if (form == Nadi2FormFactor.TOUCH) press("Cashouts")
            seePart("Paid")
            seePart("Rejected")
            seePart("The name did not match")
            shot("cashouts-settled-$form")
        }
        // Each once only, and what came back can be used.
        assertTrue(runCatching { aina.settle(rejected, "paid", "sentMyrSen" to 9_000, "bankReference" to "TEST-2") }.isFailure)
        assertEquals("processing", aina.cashOut(2_500).value().status)
    }

    @Test
    fun theListsAreThoseOfTheDatabaseToTheirEnd() {
        val aina = person("Aina")
        val code = aina.overview().code
        for (n in 1..23) person("Person$n", code).pays(if (n <= 9) "max" else "pro")
        aina.age(days = 46)
        for (n in 1..19) aina.convert(500L + n).value()
        for (n in 1..3) aina.cashOut(2_000L + n).value()
        val rows = aina.rows()

        fun <T> all(read: suspend (String?) -> Nadi2Result<AffiliatePage<T>>): List<List<T>> = runBlocking {
            buildList {
                var cursor: String? = null
                do {
                    val page = read(cursor).value()
                    add(page.items)
                    cursor = page.nextCursor
                } while (cursor != null)
            }
        }
        val referrals = all(aina.api::referrals)
        val earnings = all(aina.api::earnings)
        val payouts = all(aina.api::payouts)
        assertEquals(listOf(listOf(20, 3), listOf(20, 3), listOf(20, 2)), listOf(referrals, earnings, payouts).map { list -> list.map { it.size } })
        assertEquals(rows.list("referrals").map { it.jsonPrimitive.content }, referrals.flatten().map { it.id })
        assertEquals(rows.list("earnings").map { it.jsonObject.run { Triple(text("id"), number("amountCents"), number("paymentCents")) } }, earnings.flatten().map { Triple(it.id, it.amountCents, it.paymentCents) })
        assertEquals(rows.list("payouts").map { it.jsonObject.run { listOf(text("id"), text("status"), text("type"), number("amountCents"), number("bonusCents"), text("last4")) } }, payouts.flatten().map { listOf(it.id, it.status, it.type, it.amountCents, it.bonusCents, it.bank?.last4) })
        // What is left is what was earned less what was used.
        val left = earnings.flatten().sumOf { it.amountCents } - payouts.flatten().sumOf { it.amountCents }
        assertEquals(left, aina.overview().availableCents)
        assertEquals(left, earnings.flatten().sumOf { it.unusedCents })

        for (form in Nadi2FormFactor.entries) for ((list, last) in listOf("Your referrals" to "#${referrals.flatten().last().id}", "Cashouts" to payouts.flatten().last().number)) aina.page(form) {
            press(if (form == Nadi2FormFactor.DESKTOP) "Show all: $list" else list)
            see("Show more")
            assertFalse(has(last))
            press("Show more")
            seePart(last)
            until("the end of $list") { !shows("Show more") }
            shot("all-${list.filter { it.isLetter() }}-$form")
        }
    }

    @Test
    fun withTheProgramOffThereIsNoPageAndNoRoute() {
        assumeTrue("NADI2_TEST_SERVER_WITHOUT_AFFILIATE is not set", !without.isNullOrBlank())
        val aina = earner("max", "max")
        val before = aina.rows()
        val there = session(without!!).also { runBlocking { it.signIn(aina.email, password).value() } }
        for (form in Nadi2FormFactor.entries) aina.open(form, at = there) {
            see("General")
            // Time enough for the plan to come, which would bring it.
            runBlocking { delay(2_000) }
            waitForIdle()
            assertFalse(shows("Affiliate"))
            shot("off-settings-$form")
        }
        val api = AppApiAffiliate(there.appTransport())
        runBlocking {
            val request = UUID.randomUUID().toString()
            val answers = listOf(
                api.overview(), api.referrals(), api.earnings(), api.payouts(), api.setCode("another1"), api.convert(500, request), api.cashOut(2_000, request, maybank),
            )
            for ((n, answer) in answers.withIndex()) assertEquals(404, assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(answer, "$n").error, "$n").status, "$n")
            assertNull(there.referralCodeDays())
        }
        assertEquals(before, aina.rows())
        // The sign-up form asks for no code there.
        runDesktopComposeUiTest(1024, 1000) {
            setContent { Nadi2App(session(without), browserSignInAvailable = false) }
            press("Sign up")
            see("Create account")
            waitForIdle()
            assertFalse(has("You can also add a code"))
        }
        // What was earned is still there when it is on again.
        assertEquals(3_000, aina.overview().availableCents)
    }
}
