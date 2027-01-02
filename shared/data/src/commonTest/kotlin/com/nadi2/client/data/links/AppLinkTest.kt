package com.nadi2.client.data.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertIs

class AppLinkTest {
    @Test
    fun theMacsLinksNameABotAndOneOfItsPages() {
        assertEquals(AppLink.Chat("bot_1-A"), AppLink.of("nadi2://app/bot_1-A"))
        assertEquals(AppLink.Chat("b1"), AppLink.of("NADI2://app/b1?x=1#here"))
        assertEquals(AppLink.Page("p1", "b1"), AppLink.of("nadi2://app/b1?page=p1"))
        assertEquals(AppLink.Chat("b1"), AppLink.of("nadi2dev://app/b1"))
    }

    @Test
    fun aPageOfAnotherServerIsNotOpened() {
        // sha256("https://nadi.bot"), as the Mac app before this one writes it.
        val mark = "persist:nadi2-" + com.nadi2.client.core.Sha256.digest("https://nadi.bot".encodeToByteArray()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }.take(24)
        val page = assertIs<AppLink.Page>(AppLink.of("nadi2://app/b1?page=p1&rkPageServer=${mark.replace(":", "%3A")}"))
        assertTrue(page.isOf("https://nadi.bot"))
        assertTrue(page.isOf("https://NADI.bot:443/"))
        assertFalse(page.isOf("https://other.example"))
        assertFalse(page.isOf("http://nadi.bot"))
        assertFalse(AppLink.Page("p1", "b1", "persist:nadi2-").isOf("https://nadi.bot"))
        // sha256("https://nadi2.com"), from a link copied before the address changed.
        val former = "persist:nadi2-" + com.nadi2.client.core.Sha256.digest("https://nadi2.com".encodeToByteArray()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }.take(24)
        assertTrue(AppLink.Page("p1", "b1", former).isOf("https://nadi.bot"))
        assertFalse(AppLink.Page("p1", "b1", former).isOf("https://other.example"))
        assertTrue(AppLink.Page("p1").isOf("https://other.example"))
        assertNull(AppLink.of("nadi2://app/b1?rkPageServer=x"))
    }

    @Test
    fun thePhonesLinksNameTheirScreen() {
        assertEquals(AppLink.Chat("b1", "s1", "m1"), AppLink.of("nadi2://thread?botId=b1&spaceId=s1&messageId=m1&groupId=g1"))
        assertEquals(AppLink.Chat("b1", null, "t1"), AppLink.of("nadi2:///thread?botId=%20b1%20&spaceId=&threadId=t1"))
        assertEquals(AppLink.Group("g1", "s1"), AppLink.of("nadi2://group-thread?groupId=g1&spaceId=s1&botId=b1"))
        assertEquals(AppLink.Page("p1"), AppLink.of("nadi2://page?pageId=p1&widget=1"))
        assertEquals(AppLink.Routines("b1", "r1"), AppLink.of("nadi2://routine?botId=b1&routineId=r1"))
        assertEquals(AppLink.BotProfile("b1"), AppLink.of("nadi2://bot-profile/?botId=b1"))
        assertEquals(AppLink.BotArtifacts("b1"), AppLink.of("nadi2://artifacts?botId=b1"))
        assertEquals(AppLink.BotArtifacts("b1"), AppLink.of("nadi2://pages?botId=b1"))
        assertEquals(AppLink.Place(AppPlace.ARTIFACTS), AppLink.of("nadi2://artifacts"))
        assertEquals(AppLink.Place(AppPlace.PAGES), AppLink.of("nadi2://pages"))
        assertEquals(AppLink.Place(AppPlace.SHARED_PAGES), AppLink.of("nadi2://shared-pages"))
        assertEquals(AppLink.Place(AppPlace.HOME), AppLink.of("nadi2://"))
        assertEquals(AppLink.Place(AppPlace.MODELS), AppLink.of("nadi2:///models"))
        assertEquals(AppLink.Place(AppPlace.LANGUAGE), AppLink.of("nadi2://language?fromSettings=1"))
    }

    @Test
    fun linksForSigningInJoiningAndPayingOpenNothing() {
        for (link in listOf(
            "nadi2://sso?nonce=a&returnTo=/", "nadi2://sso/", "nadi2://sign-in?token=x", "nadi2://pair?code=1", "nadi2://mcp-oauth?code=1&state=2",
            "nadi2://join/abc", "nadi2://invite/abc", "nadi2://invite?token=abc", "nadi2://add-credit", "nadi2://paywall",
            "nadi2://api/auth/verify-email?token=x", "nadi2:///api/auth/verify-email?token=x", "nadi2://share", "nadi2://expo-sharing",
            "nadi2://live", "nadi2://live-assist", "nadi2://live/start?bot=b1", "nadi2://assist", "nadi2://screen", "nadi2:///live/allow",
            "nadi2app://auth/callback?code=1", "https://nadi.bot/api/auth/verify-email?token=x", "https://nadi.bot/join/abc", "https://nadi.bot/app/b1",
        )) assertNull(AppLink.of(link), link)
    }

    @Test
    fun badValuesOpenNothing() {
        for (link in listOf(
            "", "nadi2:", "nadi2:/app/b1", "nadi2:app/b1", "javascript:alert(1)", "file:///etc/passwd", " nadi2://app/b1", "nadi2://app/b1\n",
            "nadi2://app", "nadi2://app/", "nadi2://app//b1", "nadi2://app/../b1", "nadi2://app/b1/../../x", "nadi2://app/b1/more", "nadi2://app/%62%31", "nadi2://app/b%2F1", "nadi2://app/b 1",
            "nadi2://app/b1\\x", "nadi2://user@app/b1", "nadi2://app:80/b1", "nadi2://app/artifacts", "nadi2://app/BOARD", "nadi2://app/g", "nadi2://app/x", "nadi2://app/бот",
            "nadi2://app/" + "a".repeat(201), "nadi2://app/b1?" + "a".repeat(2_000), "nadi2://app/b1?page=../../me", "nadi2://app/b1?page=%00", "nadi2://app/b1?page=",
            "nadi2://thread", "nadi2://thread?botId=", "nadi2://thread?botId=../me", "nadi2://thread?botId=b1%2F..%2F", "nadi2://thread?botId=b1%0d%0aX:1", "nadi2://thread?botId=%zz",
            "nadi2://group-thread?botId=b1", "nadi2://page", "nadi2://page?pageId=a/b", "nadi2://artifacts?botId=<b>", "nadi2://routine?routineId=r1", "nadi2://thread/more?botId=b1", "nadi2://unknown", "nadi2://delete-account",
        )) when (link) {
            // An empty value is as good as absent, so this is the bot's chat.
            "nadi2://app/b1?page=" -> assertEquals(AppLink.Chat("b1"), AppLink.of(link))
            else -> assertNull(AppLink.of(link), link)
        }
        // A bad id beside a good one is dropped, and the chat still opens.
        assertEquals(AppLink.Chat("b1"), AppLink.of("nadi2://thread?botId=b1&spaceId=../x&messageId=%3Cscript%3E"))
        assertNotNull(AppLink.of("nadi2://app/" + "a".repeat(200)))
    }
}
