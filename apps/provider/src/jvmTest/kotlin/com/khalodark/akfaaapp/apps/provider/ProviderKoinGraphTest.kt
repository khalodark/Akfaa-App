package com.khalodark.akfaaapp.apps.provider

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.platform.AppDirectories
import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import io.ktor.client.engine.HttpClientEngine
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify

@OptIn(KoinExperimentalAPI::class)
class ProviderKoinGraphTest {

    /** Keeps the test's preference files out of the user's real application folder. */
    private val temporaryDirectories = module {
        single<AppDirectories> { AppDirectories { Files.createTempDirectory("koin-graph").toString() } }
    }

    @Test
    fun `every definition in the provider app graph has its dependencies`() {
        module { includes(providerAppModules) }.verify(
            // Created inside the definitions, not taken from the graph: coroutine scopes, the API
            // address, the platform HTTP engine and the sign-in ViewModel's clock.
            extraTypes = listOf(CoroutineScope::class, ApiConfig::class, HttpClientEngine::class, Function0::class),
        )
    }

    @Test
    fun `the provider app graph starts and resolves the language controller and sign-in`() {
        val app = koinApplication { modules(providerAppModules + temporaryDirectories) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        assertNotNull(app.koin.getOrNull<AuthRepository>())
        app.close()
    }
}
