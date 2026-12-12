package com.khalodark.akfaaapp.client.customer.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class HomeContentTest {
    private val washer = ServiceCategory("c-2", "غسالات", "Washer", "washer")
    private val services = listOf(ServiceCategory("c-1", "ثلاجات", "Fridge", "fridge"), washer)
    private val job = JobSummary("j-1", "FX-2041", JobStatus.ON_THE_WAY, "c-2", Instant.parse("2026-12-14T09:00:00Z"), total = null)
    private val loaded = HomeUiState(firstName = "Ahmad", services = ServicesState.Loaded(services), activeJob = job)

    @Test
    fun `home greets the customer and lists the services`() = runComposeUiTest {
        setContent { LocalizedAppEnvironment(AppLanguage.English) { HomeContent(loaded, onEvent = {}, onService = {}, onOpenJob = {}) } }

        onNodeWithText("Hi, Ahmad").assertExists()
        onNodeWithText("Choose a service").assertExists()
        onNodeWithText("Fridge").assertExists()
        onNodeWithText("Washer").assertExists()
    }

    @Test
    fun `the active job card names the service and its status and opens the job`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) { HomeContent(loaded, onEvent = {}, onService = {}, onOpenJob = { opened += it }) }
        }

        onNodeWithText("Washer repair").assertExists()
        onNodeWithText("On the way").assertExists()
        onNodeWithText("Track & chat").performClick()
        assertEquals(listOf("j-1"), opened)
    }

    @Test
    fun `choosing a service reports it`() = runComposeUiTest {
        val chosen = mutableListOf<ServiceCategory>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) { HomeContent(loaded, onEvent = {}, onService = { chosen += it }, onOpenJob = {}) }
        }

        onNodeWithText("Washer").performClick()
        assertEquals(listOf(washer), chosen)
    }

    @Test
    fun `the Arabic home is right to left with Arabic service names`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                HomeContent(loaded, onEvent = {}, onService = {}, onOpenJob = {})
            }
        }

        onNodeWithText("مرحبًا، Ahmad").assertExists()
        onNodeWithText("اختر خدمة").assertExists()
        onNodeWithText("غسالات").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `without a name or an active job the greeting is plain and there is no job card`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                HomeContent(HomeUiState(services = ServicesState.Loaded(services)), onEvent = {}, onService = {}, onOpenJob = {})
            }
        }

        onNodeWithText("Hi").assertExists()
        onNodeWithText("Track & chat").assertDoesNotExist()
    }

    @Test
    fun `services show loading and a failure can be retried`() = runComposeUiTest {
        val events = mutableListOf<HomeEvent>()
        var state by androidx.compose.runtime.mutableStateOf(HomeUiState())
        setContent { LocalizedAppEnvironment(AppLanguage.English) { HomeContent(state, onEvent = { events += it }, onService = {}, onOpenJob = {}) } }

        onNodeWithTag(HomeTags.SERVICES_LOADING).assertExists()
        state = HomeUiState(services = ServicesState.Failed)
        onNodeWithText("We couldn’t load the services.").assertExists()
        onNodeWithText("Try again").performClick()
        assertEquals(listOf<HomeEvent>(HomeEvent.RetryServices), events)
    }
}
