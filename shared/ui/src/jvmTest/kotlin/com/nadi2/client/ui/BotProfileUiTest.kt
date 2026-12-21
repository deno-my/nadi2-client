package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class BotProfileUiTest {
    private val profile = BotProfile(
        id = "b1",
        name = "Nadi",
        description = "Plans trips",
        instructions = "Keep it short. Use Malaysian time.",
        color = "#2563EB",
        modelProvider = null,
        modelId = null,
        notifyOnFinish = true,
    )

    /** Nothing on the profile promises a page the app does not have, on a phone or a computer. */
    @Test
    fun theProfileSaysComingSoonForNothing() {
        for (form in listOf(Nadi2FormFactor.TOUCH, Nadi2FormFactor.DESKTOP)) runComposeUiTest {
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    Box(Modifier.size(420.dp, 2000.dp)) {
                        BotProfileContent(
                            state = BotProfileUiState(loading = false, profile = profile),
                            wide = form == Nadi2FormFactor.DESKTOP,
                            onClose = {},
                            onEdit = {},
                            models = {},
                            onNotifications = {},
                            onRetry = {},
                        )
                    }
                }
            }
            onNodeWithText("Edit").assertExists()
            onAllNodesWithText("Message").assertCountEquals(0)
            onNodeWithText("Notifications").assertExists()
            onAllNodesWithText("Coming soon", substring = true).assertCountEquals(0)
            onAllNodesWithText("Connect apps").assertCountEquals(0)
        }
    }
}
