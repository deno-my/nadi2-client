package com.nadi2.client.data.bots

import kotlin.test.Test
import kotlin.test.assertEquals

class ModelCatalogTest {
    private val catalog = ModelCatalog(
        models = listOf(
            ModelChoice("anthropic", "claude-haiku-5-5", "Claude Haiku 5.5", recommended = true),
            ModelChoice("amazon-bedrock", "anthropic.claude-haiku-5-5", "Claude Haiku 5.5", recommended = false),
            ModelChoice("openai", "gpt-6", "GPT-6", recommended = false),
            ModelChoice("qwen-token-plan", "qwen-max", "Qwen Max", recommended = false),
        ),
        defaultProvider = "anthropic",
        defaultModel = "claude-haiku-5-5",
    )

    @Test
    fun labelsOfferedByMoreThanOneProviderAreShared() {
        assertEquals(setOf("Claude Haiku 5.5"), catalog.sharedLabels)
    }

    @Test
    fun providersHaveReadableNames() {
        assertEquals(listOf("Anthropic", "Amazon Bedrock", "OpenAI", "Qwen Token Plan"), catalog.models.map { it.providerName })
        val more = listOf("openai-codex", "cloudflare-workers-ai", "moonshotai-cn", "zai-coding-cn", "github-copilot")
        assertEquals(
            listOf("OpenAI Codex", "Cloudflare Workers AI", "Moonshot AI CN", "Z.ai Coding CN", "GitHub Copilot"),
            more.map { ModelChoice(it, "m", "M", recommended = false).providerName },
        )
    }

    @Test
    fun searchMatchesEveryWordAcrossNameAndProvider() {
        assertEquals(catalog.models, catalog.search("  "))
        assertEquals(listOf("amazon-bedrock"), catalog.search("haiku bedrock").map { it.provider })
        assertEquals(listOf("openai"), catalog.search("GPT").map { it.provider })
        assertEquals(emptyList(), catalog.search("haiku openai"))
    }
}
