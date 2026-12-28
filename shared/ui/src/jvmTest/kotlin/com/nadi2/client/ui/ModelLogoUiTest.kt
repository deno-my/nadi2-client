package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ModelAccount
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.ui.icons.ModelMarks
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.tokenColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class ModelLogoUiTest {
    private val sonnet = ModelChoice("anthropic", "sonnet", "Claude Sonnet 5.5", recommended = true)
    private val large = ModelChoice("mistral", "large", "Mistral Large", recommended = false)
    private val credit = ModelChoice("openrouter", "google/gemini-3-pro", "Google: Gemini 3 Pro", recommended = false, credit = true)
    private val bedrock = ModelChoice("amazon-bedrock", "nova", "Nova", recommended = false)
    private val offered = listOf(sonnet, large, credit, bedrock)

    /** The bot's own model is [main], or the default, Mistral's, when it is null. The catalog comes when [ready] does. */
    private fun bots(main: ModelChoice?, ready: CompletableDeferred<Unit>? = null): BotRepository {
        val bots = ModelBots(BotModels(main?.let { BotModel(it.provider, it.id) }))
        return object : BotRepository by bots {
            override suspend fun models(): Nadi2Result<ModelCatalog> {
                ready?.await()
                return Nadi2Result.Success(ModelCatalog(offered, large.provider, large.id))
            }
        }
    }

    private fun model(bots: BotRepository) = BotModelsViewModel(bots, "b1", CoroutineScope(Dispatchers.Unconfined))

    private fun ComposeUiTest.show(vm: BotModelsViewModel, formFactor: Nadi2FormFactor, name: String? = null) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = formFactor) {
            val state by vm.state.collectAsState()
            Box(Modifier.background(Color.White).padding(20.dp)) {
                ModelChip(name ?: state.modelName.orEmpty(), state.shownModel, onClick = {}, Modifier.testTag("chip"))
            }
        }
    }

    private fun ComposeUiTest.draws(ink: Color, node: SemanticsNodeInteraction = onNodeWithTag("chip")): Boolean {
        waitForIdle()
        val pixels = node.captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == ink } }
    }

    @Test
    fun aProvidersLogoIsItsOwnInItsOwnColour() {
        for ((provider, icon) in listOf("anthropic" to ModelMarks.anthropic, "google" to ModelMarks.google, "mistral" to ModelMarks.mistral, "deepseek" to ModelMarks.deepseek)) {
            assertEquals(icon to Color.Unspecified, accountLogo(provider, LightColors), provider)
        }
        // One with no colour of its own takes the text's.
        for (colors in listOf(LightColors, DarkColors)) {
            assertEquals(ModelMarks.openai to colors.foreground, accountLogo("openai", colors))
            assertEquals(ModelMarks.openrouter to colors.foreground, accountLogo("openrouter", colors))
            assertEquals(Nadi2Icons.CircleDollarSign to colors.success, accountLogo(ModelAccount.CREDIT, colors))
        }
        for (unknown in listOf("amazon-bedrock", "openai-compatible", "")) assertNull(accountLogo(unknown, LightColors), unknown)
    }

    /** The logo of a model by its [provider], [id] and [label], in light mode. */
    private fun logo(provider: String, id: String, label: String = id, credit: Boolean = false) = modelLogo(ModelChoice(provider, id, label, recommended = false, credit = credit), LightColors)?.first

    @Test
    fun aModelOnCreditHasItsMakersLogo() {
        for ((id, icon) in listOf(
            "anthropic/claude-haiku-5.5" to ModelMarks.anthropic, "openai/gpt-6-luna" to ModelMarks.openai, "google/gemini-4-neon" to ModelMarks.google,
            "deepseek/deepseek-v4.1-flash-1214" to ModelMarks.deepseek, "moonshotai/kimi-k3" to ModelMarks.moonshot, "qwen/qwen-4" to ModelMarks.qwen,
            "minimax/minimax-m3" to ModelMarks.minimax, "meta-llama/llama-5" to ModelMarks.meta, "x-ai/grok-5" to ModelMarks.xai, "mistralai/mistral-large" to ModelMarks.mistral,
        )) assertEquals(icon, logo("openrouter", id, credit = true), id)
        assertEquals(ModelMarks.anthropic, logo("anthropic", "claude-sonnet-5-5", "Claude Sonnet 5.5", credit = true), "by its provider")
        for (colors in listOf(LightColors, DarkColors)) {
            assertEquals(ModelMarks.openai to colors.foreground, modelLogo(ModelChoice("openrouter", "openai/gpt-6", "GPT-6", recommended = false, credit = true), colors))
        }
    }

    @Test
    fun aModelOnCreditOfAnUnknownMakerHasTheChip() {
        for (id in listOf("house/model", "openrouter/auto", "z-ai/glm-5.3", "plain")) assertNull(logo("openrouter", id, credit = true), id)
        // Known to be another company's, so not the logo of the provider that runs it.
        assertNull(logo("openai", "z-ai/glm-5.3"))
    }

    @Test
    fun theIdNamesTheMakerThenTheLabelThenTheProvider() {
        assertEquals(ModelMarks.anthropic, logo("openai", "anthropic/claude-x", "Google: Claude X"), "the id")
        assertEquals(ModelMarks.google, logo("openai", "house/model", "Google: Gemini X"), "the label")
        assertEquals(ModelMarks.openai, logo("openai", "house/model", "House: Model"), "the provider")
        assertEquals(ModelMarks.anthropic, logo("openrouter", "claude-x", "Anthropic: Claude X"))
        assertEquals(ModelMarks.anthropic, logo("vercel-ai-gateway", "anthropic/claude-x"))
        // No company comes first in these.
        assertNull(logo("vercel-ai-gateway", "gpt", "GPT-6"))
        assertNull(logo("github-copilot", "claude", "Claude Sonnet:5"))
        assertNull(logo("amazon-bedrock", "anthropic.claude-sonnet-5-v1:0", "Claude Sonnet 5"))
    }

    @Test
    fun aModelOnThePersonsOwnServerIsNotNamedByItsLabel() {
        assertNull(logo("openai-compatible", "local", "OpenAI: Chat"))
        assertEquals(ModelMarks.meta, logo("openai-compatible", "meta-llama/llama-5", "My model"))
    }

    @Test
    fun theButtonAndThePickerShowOneLogoAndTheAccountKeepsTheCoin() {
        val gemini = tokenColor("#8E75B2")
        val coin = LightColors.success
        for (formFactor in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) runComposeUiTest {
            val vm = model(bots(credit))
            assertEquals(credit, vm.state.value.shownModel)
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                    val state by vm.state.collectAsState()
                    Column(Modifier.background(Color.White).width(480.dp).height(600.dp)) {
                        ModelChip(state.modelName.orEmpty(), state.shownModel, onClick = {}, Modifier.testTag("chip"))
                        ModelPickerContent(ModelPickerState(state.catalog, selected = state.models?.main), ModelPickerActions(), onDone = {}, logosOnly = true)
                    }
                }
            }
            val row = onNode(hasText("Gemini 3 Pro") and isSelectable())
            val account = onNode(hasContentDescription("Nadi Bot Credit") and isSelectable())
            assertTrue(draws(gemini) && !draws(coin), "the button")
            assertTrue(draws(gemini, row) && !draws(coin, row), "the picker's row")
            assertTrue(draws(coin, account) && !draws(gemini, account), "the account")
            assertTrue(draws(tokenColor("#FA520F"), onNode(hasText("Default (Mistral Large)") and isSelectable())), "the default's row")
        }
    }

    @Test
    fun theButtonsModelIsTheBotsOwnOrTheDefault() {
        for (choice in offered) assertEquals(choice, model(bots(choice)).state.value.shownModel, choice.name)
        assertEquals(large, model(bots(null)).state.value.shownModel, "the default")
        val gone = ModelChoice("openrouter", "qwen/qwen-3", "qwen/qwen-3", recommended = false)
        assertEquals(ModelMarks.qwen, model(bots(gone)).state.value.shownModel?.let { modelLogo(it, LightColors) }?.first, "one no longer listed")
    }

    @Test
    fun theLogoChangesAtOnceWithTheModel() {
        val claude = tokenColor("#D97757")
        val mistral = tokenColor("#FA520F")
        for (formFactor in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) runComposeUiTest {
            val vm = model(bots(sonnet))
            show(vm, formFactor)
            assertTrue(draws(claude) && !draws(mistral), "the bot's own")
            vm.setMain(large)
            assertTrue(draws(mistral) && !draws(claude), "the one picked")
            vm.setMain(sonnet)
            assertTrue(draws(claude))
            vm.useDefault()
            assertTrue(draws(mistral) && !draws(claude), "the default")
            // No artwork, so the chip.
            vm.setMain(bedrock)
            assertFalse(draws(mistral) || draws(claude))
        }
    }

    @Test
    fun theButtonKeepsItsSizeWhenTheLogoComes() {
        for ((formFactor, height) in listOf(Nadi2FormFactor.DESKTOP to 28.dp, Nadi2FormFactor.TOUCH to 34.dp)) runComposeUiTest {
            val ready = CompletableDeferred<Unit>()
            val vm = model(bots(sonnet, ready))
            show(vm, formFactor, name = "Claude Sonnet 5.5")
            assertNull(vm.state.value.shownModel, "not known yet")
            assertFalse(draws(tokenColor("#D97757")))
            val before = onNodeWithTag("chip").getUnclippedBoundsInRoot().width
            ready.complete(Unit)
            assertTrue(draws(tokenColor("#D97757")))
            assertEquals(before, onNodeWithTag("chip").getUnclippedBoundsInRoot().width)
            onNodeWithTag("chip").assertHeightIsEqualTo(height)
        }
    }
}
