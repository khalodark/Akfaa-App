package com.khalodark.akfaaapp.apps.provider.androidapp

import android.app.Application
import com.khalodark.akfaaapp.apps.provider.startProviderKoin
import org.koin.android.ext.koin.androidContext

class ProviderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startProviderKoin { androidContext(this@ProviderApplication) }
    }
}
