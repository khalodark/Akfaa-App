package com.khalodark.akfaaapp.apps.customer

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.test.Test
import kotlin.test.assertNotNull

@OptIn(KoinExperimentalAPI::class)
class CustomerKoinGraphTest {

    @Test
    fun `every definition in the customer app graph has its dependencies`() {
        module { includes(customerAppModules) }.verify()
    }

    @Test
    fun `the customer app graph starts and resolves the language controller`() {
        val app = koinApplication { modules(customerAppModules) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        app.close()
    }
}
