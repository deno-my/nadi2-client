package com.nadi2.client.ui

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Entry point for the SwiftUI shell in apps/ios. */
fun MainViewController(): UIViewController = ComposeUIViewController { Nadi2App() }
