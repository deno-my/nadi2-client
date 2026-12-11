package com.nadi2.client.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.photo.CROP_MAX_ZOOM
import com.nadi2.client.ui.photo.ZoomTrack
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ZoomTrackUiTest {
    @Test
    fun theZoomFollowsTheThumbAlongTheTrack() = runComposeUiTest {
        var zoom by mutableFloatStateOf(1f)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ZoomTrack(zoom, { zoom = it }, "Zoom", Modifier.width(300.dp))
            }
        }
        onNodeWithContentDescription("Zoom").performTouchInput {
            swipe(Offset(left, centerY), Offset(centerX, centerY), durationMillis = 300)
        }
        assertEquals(1f + (CROP_MAX_ZOOM - 1f) / 2, zoom, 0.1f)

        onNodeWithContentDescription("Zoom").performTouchInput {
            swipe(Offset(centerX, centerY), Offset(right + 50f, centerY), durationMillis = 300)
        }
        assertEquals(CROP_MAX_ZOOM, zoom, 0.01f)
    }
}
