package com.nadi2.client.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator

@Composable
internal actual fun rememberHapticPlayer(): ((HapticMoment) -> Unit)? = remember {
    val selection = UISelectionFeedbackGenerator()
    val impact = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
    val done = UINotificationFeedbackGenerator();
    { moment ->
        when (moment) {
            HapticMoment.SELECTION -> selection.selectionChanged()
            HapticMoment.IMPACT -> impact.impactOccurred()
            HapticMoment.SUCCESS -> done.notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
        }
    }
}
