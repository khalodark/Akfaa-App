package com.khalodark.akfaaapp.apps.customer

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Called once from the Swift app's initializer, before any view is created. */
fun startCustomerApp() {
    startCustomerKoin()
}

/** The Compose root, hosted by the SwiftUI shell in iosApp. */
fun MainViewController(): UIViewController = ComposeUIViewController { CustomerApp() }
