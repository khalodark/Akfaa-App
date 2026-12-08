package com.khalodark.akfaaapp.client.core.localization

import com.khalodark.akfaaapp.client.core.platform.AppDirectories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * Koin module of the localization feature: the saved language preferences, one shared
 * [LanguageController] and the switcher's ViewModel. Needs the platform module's [AppDirectories].
 */
val localizationModule = module {
    single<LanguagePreferences> {
        DataStoreLanguagePreferences.create(get<AppDirectories>().dataDirectory(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }
    single { LanguageController(get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    viewModelOf(::LanguageSwitchViewModel)
}
