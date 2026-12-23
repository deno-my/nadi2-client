package com.nadi2.client.data.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class WebLinkTest {
    private val server = "https://nadi.bot"

    private fun outside(url: String): WebLink = assertIs<LinkTarget.Outside>(LinkTarget.of(url, server), url).link

    @Test
    fun theHostIsWhereABrowserWouldGo() {
        assertEquals(WebLink("https://", "docs.example.com", "/a?b=c#d"), outside("https://docs.example.com/a?b=c#d"))
        assertEquals(WebLink("https://", "example.com", "/"), outside(" HTTPS://Example.com:443 "))
        assertEquals(WebLink("http://", "example.com:8080", "/"), outside("http://example.com:8080/"))
        assertEquals("evil.example", outside("https://bank.example@evil.example/login").host)
        assertEquals("https://bank.example:pw@", outside("https://bank.example:pw@evil.example").before)
        assertEquals("evil.example", outside("https://evil.example\\@bank.example/").host)
        assertEquals("evil.example", outside("//evil.example/a").host)
        assertEquals("evil.example", outside("https:evil.example").host)
        assertEquals("evil.example", outside("https://ev\nil.example").host)
        assertEquals("[::1]", outside("http://[::1]:3000/").hostName)
    }

    @Test
    fun lettersThatLookAlikeShowAsWhatTheyAre() {
        assertEquals("xn--pple-43d.com", outside("https://\u0430pple.com").host)
        assertEquals("xn--bcher-kva.example", outside("https://b\u00fccher.example").host)
        assertEquals("xn--fiqs8s.xn--55qx5d", outside("https://\u4e2d\u56fd\u3002\u516c\u53f8").host)
        assertEquals("xn--ls8h.example", outside("https://\ud83d\udca9.example").host)
    }

    @Test
    fun theServersOwnPagesAndMailOpenWithoutAQuestion() {
        assertEquals(LinkTarget.Direct("https://nadi.bot/app/b1"), LinkTarget.of("https://nadi.bot/app/b1", server))
        assertEquals(LinkTarget.Direct("https://nadi.bot/app/b1"), LinkTarget.of("/app/b1", server))
        assertEquals(LinkTarget.Direct("mailto:a@example.com"), LinkTarget.of("mailto:a@example.com", server))
        assertEquals("nadi.bot.evil.example", outside("https://nadi.bot.evil.example").host)
        assertEquals("nadi.bot", outside("http://nadi.bot/").host)
        assertEquals("nadi.bot", outside("https://someone@nadi.bot/").host)
    }

    @Test
    fun anythingElseDoesNotOpen() {
        for (url in listOf("javascript:alert(1)", "file:///etc/passwd", "nadi2://sign-in", "https://", "https://a b.example", "https://%65vil.example", "page two", ""))
            assertNull(LinkTarget.of(url, server), url)
    }
}
