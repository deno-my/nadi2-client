package com.nadi2.client.ui

import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.device_this_computer
import com.nadi2.client.ui.resources.device_this_mac
import org.jetbrains.compose.resources.StringResource

internal actual val thisDevice: StringResource = if (System.getProperty("os.name").orEmpty().startsWith("Mac")) Res.string.device_this_mac else Res.string.device_this_computer
