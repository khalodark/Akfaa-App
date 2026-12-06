package com.khalodark.akfaaapp.apps.admindesktop

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.test.Test
import kotlin.test.assertNotNull

@OptIn(KoinExperimentalAPI::class)
class AdminKoinGraphTest {

    @Test
    fun `every definition in the admin app graph has its dependencies`() {
        module { includes(adminAppModules) }.verify()
    }

    @Test
    fun `the admin app graph starts and resolves the language controller`() {
        val app = koinApplication { modules(adminAppModules) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        app.close()
    }
}
