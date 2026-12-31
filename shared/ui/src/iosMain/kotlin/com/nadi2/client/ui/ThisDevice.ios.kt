package com.nadi2.client.ui

import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.device_this_ipad
import com.nadi2.client.ui.resources.device_this_iphone
import org.jetbrains.compose.resources.StringResource
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad

internal actual val thisDevice: StringResource =
    if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) Res.string.device_this_ipad else Res.string.device_this_iphone
