package com.khalodark.akfaaapp

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "AkfaaApp") {
        App()
    }
}
