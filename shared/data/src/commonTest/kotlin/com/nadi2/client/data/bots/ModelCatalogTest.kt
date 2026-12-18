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

    @Test
    fun onlyConnectedProvidersAndWhatNeedsNoKeyAreOffered() {
        val models = listOf(
            ModelChoice("anthropic", "credit", "Sonnet", recommended = false, credit = true),
            ModelChoice("azure", "gpt-6", "GPT-6", recommended = false),
            ModelChoice("groq", "hosted", "Hosted", recommended = false, managed = true),
            ModelChoice("groq", "own", "Own", recommended = false),
            ModelChoice("mistral", "large", "Large", recommended = false),
        )
        fun offered(connected: ConnectedProviders) =
            ModelCatalog(models, "mistral", "large", connected).accountsToPick(setOf("mistral")).map { account -> account.id to account.models.map { it.id } }
        assertEquals(
            listOf(ModelAccount.CREDIT to listOf("credit"), "azure" to listOf("gpt-6"), "groq" to listOf("hosted")),
            offered(ConnectedProviders(setOf("azure-openai-responses", "elevenlabs"), known = true)),
        )
        assertEquals(listOf(ModelAccount.CREDIT to listOf("credit"), "groq" to listOf("hosted")), offered(ConnectedProviders(emptySet(), known = true)))
        assertEquals(listOf(ModelAccount.CREDIT, "groq", "mistral"), offered(ConnectedProviders.UNKNOWN).map { it.first })
    }

    @Test
    fun creditIsTheFirstAccountAndKeepsTheServersOrder() {
        val catalog = ModelCatalog(
            listOf(
                ModelChoice("openrouter", "z", "Zed", recommended = false, credit = true, serverProviderName = "OpenRouter"),
                ModelChoice("openrouter", "a", "Ace", recommended = false, credit = true, serverProviderName = "OpenRouter"),
                ModelChoice("openrouter", "own", "Anthropic: Claude Opus 5.5", recommended = false),
                ModelChoice("deepseek", "v4", "DeepSeek V4", recommended = false),
                ModelChoice("azure", "gpt-6", "GPT-6", recommended = false),
            ),
            defaultProvider = "openrouter",
            defaultModel = "a",
        )
        assertEquals(listOf("Nadi Bot Credit", "Azure", "DeepSeek", "OpenRouter"), catalog.accounts.map { it.name })
        assertEquals(listOf("Zed", "Ace"), catalog.accounts.first().models.map { it.name })
        assertEquals("Nadi Bot Credit", catalog.accountOf("openrouter", "a")?.name)
        assertEquals("OpenRouter", catalog.accountOf("openrouter", "own")?.name)
        assertEquals("DeepSeek", catalog.accountOf("deepseek", "retired-model")?.name)
        assertEquals("GPT-6", catalog.find("azure-openai-responses", "gpt-6")?.label)
        assertEquals("Claude Opus 5.5", catalog.find("openrouter", "own")?.name)
    }
}
