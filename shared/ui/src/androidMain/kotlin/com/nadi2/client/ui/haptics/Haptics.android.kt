package com.nadi2.client.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** The view's own feedback, which follows the phone's touch settings. */
@Composable
internal actual fun rememberHapticPlayer(): ((HapticMoment) -> Unit)? {
    val view = LocalHapticFeedback.current
    return remember(view) {
        { moment ->
            view.performHapticFeedback(
                when (moment) {
                    HapticMoment.SELECTION -> HapticFeedbackType.SegmentTick
                    HapticMoment.IMPACT -> HapticFeedbackType.ContextClick
                    HapticMoment.SUCCESS -> HapticFeedbackType.Confirm
                },
            )
        }
    }
}
