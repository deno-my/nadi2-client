package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
    private val credit = ModelChoice("openrouter", "gemini", "Gemini 3 Pro", recommended = false, credit = true)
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
                ModelChip(name ?: state.modelName.orEmpty(), state.modelAccountId, onClick = {}, Modifier.testTag("chip"))
            }
        }
    }

    private fun ComposeUiTest.draws(ink: Color): Boolean {
        waitForIdle()
        val pixels = onNodeWithTag("chip").captureToImage().toPixelMap()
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

    @Test
    fun theButtonsAccountIsThePickersOne() {
        for (choice in offered) assertEquals(choice.accountId, model(bots(choice)).state.value.modelAccountId, choice.name)
        assertEquals("mistral", model(bots(null)).state.value.modelAccountId, "the default")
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
            assertNull(vm.state.value.modelAccountId, "not known yet")
            assertFalse(draws(tokenColor("#D97757")))
            val before = onNodeWithTag("chip").getUnclippedBoundsInRoot().width
            ready.complete(Unit)
            assertTrue(draws(tokenColor("#D97757")))
            assertEquals(before, onNodeWithTag("chip").getUnclippedBoundsInRoot().width)
            onNodeWithTag("chip").assertHeightIsEqualTo(height)
        }
    }
}
