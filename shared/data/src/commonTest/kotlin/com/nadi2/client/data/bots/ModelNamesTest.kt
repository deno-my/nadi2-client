package com.nadi2.client.data.bots

import com.nadi2.client.data.models.OPENAI_COMPATIBLE
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelNamesTest {
    @Test
    fun aModelTheCatalogDoesNotListIsNamedFromItsId() {
        val names = mapOf(
            "deepseek/deepseek-v4.1-flash-1017" to "DeepSeek V4.1 Flash 1017",
            "anthropic/claude-sonnet-5.5" to "Claude Sonnet 5.5",
            "claude-haiku-5-5" to "Claude Haiku 5.5",
            "us.anthropic.claude-sonnet-5-5-v1:0" to "Claude Sonnet 5.5",
            "openai/gpt-5.5-mini" to "GPT-5.5 Mini",
            "openai/gpt-oss-120b" to "GPT OSS 120b",
            "o3-mini" to "o3 Mini",
            "z-ai/glm-5:free" to "GLM 5 Free",
            "example-model" to "Example Model",
        )
        assertEquals(names.values.toList(), names.keys.map { readableModelName("openrouter", it) })
    }

    @Test
    fun aModelOnThePersonsOwnServerKeepsTheNameItHasThere() {
        assertEquals("team/qwen3-coder:30b", readableModelName(OPENAI_COMPATIBLE, "team/qwen3-coder:30b"))
    }

    @Test
    fun theCatalogsNameComesFirst() {
        val listed = ModelChoice("openrouter", "deepseek/deepseek-v4.1-flash-1214", "DeepSeek: DeepSeek V4.1 Flash", recommended = true)
        val catalog = ModelCatalog(listOf(listed), "openrouter", "deepseek/deepseek-v4.1-flash-1017")
        assertEquals("DeepSeek V4.1 Flash", catalog.nameOf("openrouter", listed.id))
        assertEquals("DeepSeek V4.1 Flash 1017", catalog.defaultName)
        assertEquals("DeepSeek V4.1 Flash", catalog.copy(defaultModel = listed.id).defaultName)
        assertEquals(null, ModelCatalog.EMPTY.defaultName)
    }
}
