package com.nadi2.client.cli

import com.github.ajalt.clikt.testing.test
import kotlin.test.Test
import kotlin.test.assertEquals

class Nadi2CommandTest {
    @Test
    fun printsDefaultServer() {
        val result = Nadi2Command().test("")
        assertEquals("Nadi Bot CLI 2.0.0\nServer: https://nadi.bot\n", result.stdout)
    }

    @Test
    fun acceptsServerOption() {
        val result = Nadi2Command().test("--server https://example.test/")
        assertEquals("Nadi Bot CLI 2.0.0\nServer: https://example.test\n", result.stdout)
    }

    @Test
    fun printsVersion() {
        val result = Nadi2Command().test("--version")
        assertEquals("Nadi Bot CLI 2.0.0\n", result.stdout)
    }
}
