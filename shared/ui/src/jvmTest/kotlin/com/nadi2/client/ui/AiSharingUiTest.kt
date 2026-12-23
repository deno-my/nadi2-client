package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiRecipient
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(ExperimentalTestApi::class)
class AiSharingUiTest {
    private val server = FakeChat()

    @Test
    fun theQuestionNamesTheServiceAndTakesTheAnswer() = runComposeUiTest {
        val consent = AiConsent()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val answers = CopyOnWriteArrayList<Boolean>()
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AiConsentQuestion(consent) } }
        for (press in listOf("Not now", "Allow")) {
            scope.launch { answers += consent.ask(AiRecipient("m1", "Example AI", AiRecipient.MODEL)) }
            waitUntilExactlyOneExists(hasText("Send data to Example AI?"), timeoutMillis = 10_000)
            onNodeWithText(press).performClick()
            onNodeWithText("Send data to Example AI?").assertDoesNotExist()
        }
        waitUntil { answers.size == 2 }
        assertEquals(listOf(false, true), answers.toList())
        scope.cancel()
    }

    @Test
    fun oneServiceIsWithdrawnInDataSharing() = runComposeUiTest {
        val list = { allowed: Boolean -> """{"scope":"s","version":"v","recipients":[{"key":"m1","name":"Example AI","use":"model","allowed":$allowed}]}""" }
        server.answers["/api/app/ai-consent"] = HttpStatusCode.OK to list(true)
        server.answers["/api/app/ai-consent/revoke"] = HttpStatusCode.OK to list(false)
        val model = AiSharingViewModel(AiSharingApi(server.transport), AiConsent(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { AiSharingPage(model) } }
        waitUntilExactlyOneExists(isToggleable(), timeoutMillis = 10_000)
        onNode(isToggleable()).performClick()
        waitUntil { model.state.value.sharing?.recipients?.single()?.allowed == false }
        assertEquals("""{"key":"m1"}""", server.posted.last().second)
    }
}
