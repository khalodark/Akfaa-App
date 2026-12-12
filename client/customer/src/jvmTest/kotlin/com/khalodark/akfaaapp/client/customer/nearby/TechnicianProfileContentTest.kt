package com.khalodark.akfaaapp.client.customer.nearby

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.OpeningHours
import com.khalodark.akfaaapp.client.data.discovery.TechnicianProfile
import com.khalodark.akfaaapp.client.data.discovery.TechnicianReview
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class TechnicianProfileContentTest {
    private val categories = listOf(ServiceCategory("c-1", "ثلاجات", "Fridge", "fridge"), ServiceCategory("c-2", "غسالات", "Washer", "washer"))
    private val khaled = technician("p-1", "Khaled Nasser", distanceM = 1_200, rating = 4.8, count = 126, open = true, verified = true)
    private val profile = TechnicianProfile(
        id = "p-1", displayName = "Khaled Nasser", bio = "I repair washing machines and fridges.", yearsExperience = 9, verified = true,
        travelRadiusM = 10_000, categoryIds = listOf("c-2", "c-1"),
        hours = listOf(OpeningHours(6, "08:00", "20:00"), OpeningHours(1, "08:00", "20:00")),
        ratingAvg = 4.8, ratingCount = 126,
        reviews = listOf(TechnicianReview(5, "Came on time and fixed it.", Instant.parse("2026-12-01T10:00:00Z"))),
        visitFee = Money(5_000),
    )

    @Test
    fun `the profile shows the technician with services and hours and reviews`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                TechnicianProfileContent(khaled, TechnicianProfileState.Loaded(profile), categories, onBack = {}, onRetry = {})
            }
        }

        onNodeWithText("KN").assertExists()
        onNodeWithText("Khaled Nasser").assertExists()
        onNodeWithText("4.8 (126) · 1.2 km away").assertExists()
        onNodeWithText("ID verified").assertExists()
        onNodeWithText("9 yrs experience").assertExists()
        onNodeWithText("I repair washing machines and fridges.").assertExists()
        onNodeWithText("Inspection visit").assertExists()
        onNodeWithText("5.000 JOD").assertExists()
        onNodeWithText("Washer").assertExists()
        onNodeWithText("Fridge").assertExists()
        onNodeWithText("Open now").assertExists()
        onNodeWithText("Saturday").assertExists()
        onNodeWithText("Friday").assertExists()
        onNodeWithText("Up to 10.0 km").assertExists()
        onNodeWithText("Came on time and fixed it.").assertExists()
        onNodeWithText("1 Dec").assertExists()
    }

    @Test
    fun `back closes the profile`() = runComposeUiTest {
        var closed = 0
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                TechnicianProfileContent(khaled, TechnicianProfileState.Loading, categories, onBack = { closed++ }, onRetry = {})
            }
        }

        onNodeWithTag(TechnicianProfileTags.LOADING).assertExists()
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun `a failed or gone profile says so`() = runComposeUiTest {
        var state by mutableStateOf<TechnicianProfileState>(TechnicianProfileState.Failed(DiscoveryError.Unavailable))
        var retried = 0
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                TechnicianProfileContent(khaled, state, categories, onBack = {}, onRetry = { retried++ })
            }
        }

        onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
        state = TechnicianProfileState.Gone
        onNodeWithText("This technician is no longer available.").assertExists()
    }

    @Test
    fun `the Arabic profile is right to left`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                TechnicianProfileContent(khaled, TechnicianProfileState.Loaded(profile), categories, onBack = {}, onRetry = {})
            }
        }

        onNodeWithText("زيارة الكشف").assertExists()
        onNodeWithText("5.000 د.أ").assertExists()
        onNodeWithText("غسالات").assertExists()
        onNodeWithText("السبت").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `a loaded profile offers Request a visit and a failed one does not`() = runComposeUiTest {
        var state by mutableStateOf<TechnicianProfileState>(TechnicianProfileState.Loaded(profile))
        var requested = 0
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                TechnicianProfileContent(khaled, state, categories, onBack = {}, onRetry = {}, onRequestVisit = { requested++ })
            }
        }

        onNodeWithText("Request a visit").performClick()
        assertEquals(1, requested)
        state = TechnicianProfileState.Gone
        onNodeWithText("Request a visit").assertDoesNotExist()
    }
}
