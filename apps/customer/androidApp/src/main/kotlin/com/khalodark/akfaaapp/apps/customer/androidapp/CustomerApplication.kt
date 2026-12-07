package com.khalodark.akfaaapp.apps.customer.androidapp

import android.app.Application
import com.khalodark.akfaaapp.apps.customer.startCustomerKoin
import org.koin.android.ext.koin.androidContext

/** Android entry point of the Customer app: starts Koin with the Android context. */
class CustomerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startCustomerKoin { androidContext(this@CustomerApplication) }
    }
}
