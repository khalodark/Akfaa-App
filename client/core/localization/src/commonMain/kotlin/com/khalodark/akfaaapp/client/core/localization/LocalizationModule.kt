package com.khalodark.akfaaapp.client.core.localization

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val localizationModule = module {
    single { LanguageController() }
    viewModelOf(::LanguageSwitchViewModel)
}
