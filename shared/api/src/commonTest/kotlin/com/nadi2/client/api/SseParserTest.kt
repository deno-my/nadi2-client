package com.nadi2.client.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SseParserTest {
    private fun parse(vararg lines: String): List<SseEvent> {
        val parser = SseParser()
        return lines.mapNotNull { parser.feed(it) }
    }

    @Test
    fun readsNamedEventWithData() {
        val events = parse("event: message", "data: {\"a\":1}", "id: 7", "")
        assertEquals(listOf(SseEvent("message", "{\"a\":1}", "7")), events)
    }

    @Test
    fun defaultsTheTypeToMessage() {
        assertEquals("message", parse("data: x", "").single().event)
    }

    @Test
    fun joinsDataLinesWithNewlines() {
        assertEquals("one\ntwo", parse("data: one", "data: two", "").single().data)
    }

    @Test
    fun ignoresCommentsAndUnknownFields() {
        val events = parse(": keep-alive", "", "foo: bar", "data:x", "")
        assertEquals(listOf(SseEvent("message", "x")), events)
    }

    @Test
    fun keepsValueAfterColonWithoutSpace() {
        assertEquals(" spaced", parse("data:  spaced", "").single().data)
    }

    @Test
    fun dispatchesDoneWithoutData() {
        assertEquals(listOf(SseEvent("done", "")), parse("event: done", ""))
    }

    @Test
    fun blankLineAloneSendsNothing() {
        val parser = SseParser()
        assertNull(parser.feed(""))
    }

    @Test
    fun readsRetryAndKeepsLastIdAcrossEvents() {
        val events = parse("id: 1", "retry: 3000", "data: a", "", "data: b", "")
        assertEquals(SseEvent("message", "a", "1", 3000), events[0])
        assertEquals("1", events[1].id)
    }
}
