package com.khalodark.akfaaapp.apps.provider

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.test.Test
import kotlin.test.assertNotNull

@OptIn(KoinExperimentalAPI::class)
class ProviderKoinGraphTest {

    @Test
    fun `every definition in the provider app graph has its dependencies`() {
        module { includes(providerAppModules) }.verify()
    }

    @Test
    fun `the provider app graph starts and resolves the language controller`() {
        val app = koinApplication { modules(providerAppModules) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        app.close()
    }
}
