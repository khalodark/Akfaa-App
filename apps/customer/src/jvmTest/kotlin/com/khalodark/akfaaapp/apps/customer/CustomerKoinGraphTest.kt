package com.khalodark.akfaaapp.apps.customer

import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.platform.AppDirectories
import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import com.khalodark.akfaaapp.client.data.jobs.JobsRepository
import com.khalodark.akfaaapp.client.customer.nearby.CustomerLocation
import com.khalodark.akfaaapp.client.data.booking.BookingRepository
import com.khalodark.akfaaapp.client.data.chat.ChatRepository
import com.khalodark.akfaaapp.client.data.chat.RealtimeChannel
import com.khalodark.akfaaapp.client.data.catalog.CatalogRepository
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryRepository
import com.khalodark.akfaaapp.client.data.account.AccountRepository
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
class CustomerKoinGraphTest {

    /** Keeps the test's preference files out of the user's real application folder. */
    private val temporaryDirectories = module {
        single<AppDirectories> { AppDirectories { Files.createTempDirectory("koin-graph").toString() } }
    }

    @Test
    fun `every definition in the customer app graph has its dependencies`() {
        module { includes(customerAppModules) }.verify(
            // Created inside the definitions, not taken from the graph: coroutine scopes, the API
            // address, the platform HTTP engine and the sign-in ViewModel's clock.
            extraTypes = listOf(CoroutineScope::class, ApiConfig::class, HttpClientEngine::class, Function0::class),
        )
    }

    @Test
    fun `the customer app graph starts and resolves the language controller, sign-in, jobs, catalog and account`() {
        val app = koinApplication { modules(customerAppModules + temporaryDirectories) }

        assertNotNull(app.koin.getOrNull<LanguageController>())
        assertNotNull(app.koin.getOrNull<AuthRepository>())
        assertNotNull(app.koin.getOrNull<JobsRepository>())
        assertNotNull(app.koin.getOrNull<CatalogRepository>())
        assertNotNull(app.koin.getOrNull<DiscoveryRepository>())
        assertNotNull(app.koin.getOrNull<CustomerLocation>())
        assertNotNull(app.koin.getOrNull<BookingRepository>())
        assertNotNull(app.koin.getOrNull<ChatRepository>())
        assertNotNull(app.koin.getOrNull<RealtimeChannel>())
        assertNotNull(app.koin.getOrNull<AccountRepository>())
        app.close()
    }
}
