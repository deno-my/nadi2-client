package com.nadi2.client.ui.storage

import androidx.compose.ui.test.ExperimentalTestApi
import com.nadi2.client.ui.organization.OrganizationHome
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Settings, Cloud storage. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class StorageUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun ownersAndAdminsSeeWhatTheOrganizationKeeps() {
        for ((role, form) in listOf("owner" to Nadi2FormFactor.DESKTOP, "admin" to Nadi2FormFactor.TOUCH)) OrganizationHome(role).section(form, "Cloud storage") {
            waitFor("21 GB in use")
            waitFor("menu.pdf")
            assertTrue(shows("Writer"))
        }
    }

    @Test
    fun aMemberIsNotShownTheSection() {
        val fake = OrganizationHome("member")
        fake.section {
            waitFor("3 people")
            assertFalse(shows("Cloud storage"))
        }
        assertFalse("/storage-usage" in fake.home.asked)
    }

    @Test
    fun whatCouldNotBeReadIsAskedForAgain() {
        val fake = OrganizationHome("owner")
        fake.home.answer("/storage-usage", """{"code":"INTERNAL","status":500,"message":"Boom"}""", 500)
        fake.section(name = "Cloud storage") {
            waitFor("Try again")
            fake.home.answer("/storage-usage", OrganizationHome.STORAGE)
            press("Try again")
            waitFor("21 GB in use")
        }
    }
}
