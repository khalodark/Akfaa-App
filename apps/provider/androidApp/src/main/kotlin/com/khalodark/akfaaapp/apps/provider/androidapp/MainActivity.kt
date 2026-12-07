package com.khalodark.akfaaapp.apps.provider.androidapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.khalodark.akfaaapp.apps.provider.ProviderApp

/** The Provider app's single Activity; all screens are Compose content inside it. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ProviderApp() }
    }
}
