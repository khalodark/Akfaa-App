package com.khalodark.akfaaapp.apps.customer

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify
import com.khalodark.akfaaapp.client.core.platform.AppDirectories
import kotlinx.coroutines.CoroutineScope
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull

@OptIn(KoinExperimentalAPI::class)
class CustomerKoinGraphTest {

    /** Keeps the test's preference files out of the user's real application folder. */
    private val temporaryDirectories = module {
        single<AppDirectories> { AppDirectories { Files.createTempDirectory("koin-graph").toString() } }
    }

    @Test
    fun `every definition in the customer app graph has its dependencies`() {
        module { includes(customerAppModules) }.verify(
            // Scopes are created inside the definitions, not taken from the graph.
            extraTypes = listOf(CoroutineScope::class),
        )
    }

    @Test
    fun `the customer app graph starts and resolves the language controller`() {
        val app = koinApplication { modules(customerAppModules + temporaryDirectories) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        app.close()
    }
}
