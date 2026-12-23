package com.nadi2.client.ui.photo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.cards.RemoteImages
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PersonAvatarUiTest {
    private val png = Surface.makeRasterN32Premul(8, 8).makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
    private val fromWeb = CopyOnWriteArrayList<String>()
    private val fromServer = CopyOnWriteArrayList<String>()

    private fun show(picture: String?, loads: Boolean = true, lettered: Boolean) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalRemoteImages provides RemoteImages { fromWeb += it; png.takeIf { loads } },
                LocalBotPhotos provides BotPhotos { fromServer += it; Nadi2Result.Success(png) },
            ) { Nadi2Theme(darkTheme = false) { PersonAvatar("Aina", 40.dp, picture = picture) } }
        }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("A").run { if (lettered) assertExists() else assertDoesNotExist() } }.isSuccess }
    }

    @Test
    fun aPictureOnTheWebIsReadWithoutTheAccount() {
        show("https://pictures.example.test/aina.png", lettered = false)
        assertEquals(listOf("https://pictures.example.test/aina.png"), fromWeb.toList())
        assertEquals(emptyList(), fromServer.toList())
    }

    @Test
    fun aLetterStandsInWithoutOne() {
        show(null, lettered = true)
        show("https://pictures.example.test/gone.png", loads = false, lettered = true)
    }
}
