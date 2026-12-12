package com.khalodark.akfaaapp.client.customer.nearby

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
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NearbyContentTest {
    private val washer = ServiceCategory("c-2", "غسالات", "Washer", "washer")
    private val khaled = technician("p-1", "Khaled Nasser", distanceM = 1_200, rating = 4.8, count = 126, open = true, verified = true)
    private val yousef = technician("p-3", "Yousef Tamimi", distanceM = 3_100, rating = null, count = 0, open = false, verified = false)
    private val loaded = NearbyUiState(categoryId = "c-2", categories = listOf(washer), results = NearbyResults.Loaded(listOf(khaled, yousef)))

    @Test
    fun `the list shows the service and each technician's rating and distance and hours`() = runComposeUiTest {
        setContent { LocalizedAppEnvironment(AppLanguage.English) { NearbyContent(loaded, onEvent = {}, onChooseService = {}) } }

        onNodeWithText("Washer repair").assertExists()
        onNodeWithText("2 technicians nearby").assertExists()
        onNodeWithText("Khaled Nasser").assertExists()
        onNodeWithText("KN").assertExists()
        onNodeWithText("4.8 (126) · 1.2 km · Open").assertExists()
        onNodeWithText("ID verified").assertExists()
        onNodeWithText("New · 3.1 km · Closed").assertExists()
    }

    @Test
    fun `chips toggle filters and a row opens the technician`() = runComposeUiTest {
        val events = mutableListOf<NearbyEvent>()
        setContent { LocalizedAppEnvironment(AppLanguage.English) { NearbyContent(loaded, onEvent = { events += it }, onChooseService = {}) } }

        onNodeWithText("Open now").performClick()
        onNodeWithText("4.5+").performClick()
        onNodeWithText("Verified").performClick()
        onNodeWithText("Nearest").performClick()
        onNodeWithText("Khaled Nasser").performClick()

        assertEquals(
            listOf(
                NearbyEvent.Toggle(NearbyFilter.OpenNow),
                NearbyEvent.Toggle(NearbyFilter.TopRated),
                NearbyEvent.Toggle(NearbyFilter.Verified),
                NearbyEvent.Toggle(NearbyFilter.Nearest),
                NearbyEvent.Open(khaled),
            ),
            events,
        )
    }

    @Test
    fun `before a service is chosen the customer is sent to Home`() = runComposeUiTest {
        var chose = 0
        setContent { LocalizedAppEnvironment(AppLanguage.English) { NearbyContent(NearbyUiState(), onEvent = {}, onChooseService = { chose++ }) } }

        onNodeWithText("Choose a service to see technicians near you.").assertExists()
        onNodeWithText("Choose a service").performClick()
        assertEquals(1, chose)
    }

    @Test
    fun `loading and empty and failed and no location states`() = runComposeUiTest {
        var state by androidx.compose.runtime.mutableStateOf(loaded.copy(results = NearbyResults.Loading))
        val events = mutableListOf<NearbyEvent>()
        setContent { LocalizedAppEnvironment(AppLanguage.English) { NearbyContent(state, onEvent = { events += it }, onChooseService = {}) } }

        onNodeWithTag(NearbyTags.LOADING).assertExists()
        state = loaded.copy(results = NearbyResults.Loaded(emptyList()))
        onNodeWithText("No technicians offer this service near you yet.").assertExists()
        state = loaded.copy(results = NearbyResults.Loaded(listOf(yousef)), filters = setOf(NearbyFilter.OpenNow))
        onNodeWithText("No technicians match these filters.").assertExists()
        state = loaded.copy(results = NearbyResults.NoLocation)
        onNodeWithText("We need your address to find technicians near you.").assertExists()
        state = loaded.copy(results = NearbyResults.Failed(DiscoveryError.NoConnection))
        onNodeWithText("You’re offline. Check your connection and try again.").assertExists()
        onNodeWithText("Try again").performClick()
        assertEquals(listOf<NearbyEvent>(NearbyEvent.Retry), events)
    }

    @Test
    fun `the Arabic list is right to left with Arabic names and Western digits`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                NearbyContent(loaded, onEvent = {}, onChooseService = {})
            }
        }

        onNodeWithText("صيانة غسالات").assertExists()
        onNodeWithText("4.8 (126) · 1.2 كم · مفتوح").assertExists()
        onNodeWithText("مفتوح الآن").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }
}
