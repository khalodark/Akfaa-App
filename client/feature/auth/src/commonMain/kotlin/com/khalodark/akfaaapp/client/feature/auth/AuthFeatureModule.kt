package com.khalodark.akfaaapp.client.feature.auth

import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Koin module of the sign-in feature. Needs the auth data module. */
val authFeatureModule = module {
    viewModel { SignInViewModel(get()) }
    viewModelOf(::SessionViewModel)
    viewModelOf(::ProfileViewModel)
}
