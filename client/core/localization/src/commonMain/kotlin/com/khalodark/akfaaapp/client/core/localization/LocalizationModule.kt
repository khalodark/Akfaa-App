package com.khalodark.akfaaapp.client.core.localization

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Koin module of the localization feature: one shared [LanguageController] and the switcher's ViewModel. */
val localizationModule = module {
    single { LanguageController() }
    viewModelOf(::LanguageSwitchViewModel)
}
