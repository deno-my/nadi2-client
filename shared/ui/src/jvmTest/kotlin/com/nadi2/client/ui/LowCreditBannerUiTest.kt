package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LowCreditBannerUiTest {
    @Test
    fun theOwnerAddsCreditFromIt() = runComposeUiTest {
        var asked = 0
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.width(280.dp)) { LowCreditBanner(HomeNotices(lowCredit = LowCredit(canManage = true))) { asked++ } }
            }
        }
        onNodeWithText("You're low on credit. Bot computers and hosted models need credit to run.").assertExists()
        onNodeWithText("Add credit").performClick()
        assertEquals(1, asked)
    }

    @Test
    fun aMemberIsToldToAskTheOwner() = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { LowCreditBanner(HomeNotices(lowCredit = LowCredit(canManage = false))) {} }
        }
        onNodeWithText("You're low on credit. Bot computers and hosted models need credit to run. Ask the account owner to add credit.").assertExists()
        onNodeWithText("Add credit").assertDoesNotExist()
    }

    @Test
    fun enoughCreditShowsNothing() = runComposeUiTest {
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { LowCreditBanner(HomeNotices()) {} } }
        onNodeWithTag(LOW_CREDIT_TAG).assertDoesNotExist()
    }
}
