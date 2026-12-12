package com.khalodark.akfaaapp.client.customer.requests

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.client.data.jobs.JobsError
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class MyRequestsContentTest {
    private val washer = JobSummary("j-1", "FX-2041", JobStatus.ON_THE_WAY, "cat-washer", Instant.parse("2026-12-14T09:00:00Z"), Money(45_500))

    @Test
    fun `a job row shows its code, status, visit time and total`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                MyRequestsContent(MyRequestsUiState.Loaded(listOf(washer), canLoadMore = false), onEvent = {})
            }
        }

        onNodeWithText("Request #FX-2041").assertExists()
        onNodeWithText("On the way").assertExists()
        onNodeWithText("Visit: 14 Dec, 12:00").assertExists()
        onNodeWithText("Total: 45.500 JOD").assertExists()
    }

    @Test
    fun `the Arabic list is right to left with Arabic statuses`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                MyRequestsContent(MyRequestsUiState.Loaded(listOf(washer), canLoadMore = false), onEvent = {})
            }
        }

        onNodeWithText("طلباتي").assertExists()
        onNodeWithText("في الطريق").assertExists()
        onNodeWithText("المجموع: 45.500 د.أ").assertExists()
        onNodeWithText("الزيارة: 14 كانون الأول، 12:00").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `no jobs shows the empty state`() = runComposeUiTest {
        setContent { LocalizedAppEnvironment(AppLanguage.English) { MyRequestsContent(MyRequestsUiState.Empty, onEvent = {}) } }

        onNodeWithText("No requests yet").assertExists()
    }

    @Test
    fun `loading shows a progress indicator`() = runComposeUiTest {
        setContent { LocalizedAppEnvironment(AppLanguage.English) { MyRequestsContent(MyRequestsUiState.Loading, onEvent = {}) } }

        onNodeWithTag(MyRequestsTags.LOADING).assertExists()
    }

    @Test
    fun `a failed load explains why and retries`() = runComposeUiTest {
        val events = mutableListOf<MyRequestsEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                MyRequestsContent(MyRequestsUiState.Failed(JobsError.NoConnection), onEvent = { events += it })
            }
        }

        onNodeWithText("You’re offline. Check your connection and try again.").assertExists()
        onNodeWithText("Try again").performClick()
        assertEquals(listOf<MyRequestsEvent>(MyRequestsEvent.Retry), events)
    }

    @Test
    fun `older requests are offered while there are more pages`() = runComposeUiTest {
        val events = mutableListOf<MyRequestsEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                MyRequestsContent(MyRequestsUiState.Loaded(listOf(washer), canLoadMore = true), onEvent = { events += it })
            }
        }

        onNodeWithText("Show older requests").performClick()
        assertEquals(listOf<MyRequestsEvent>(MyRequestsEvent.LoadMore), events)
    }

    @Test
    fun `a failed refresh keeps the list and shows the error`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                MyRequestsContent(
                    MyRequestsUiState.Loaded(listOf(washer), canLoadMore = false, moreError = JobsError.Unavailable),
                    onEvent = {},
                )
            }
        }

        onNodeWithText("Request #FX-2041").assertExists()
        onNodeWithText("We couldn’t load your requests. Try again in a moment.").assertExists()
    }

    @Test
    fun `tapping a request opens it`() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                MyRequestsContent(MyRequestsUiState.Loaded(listOf(washer), canLoadMore = false), onEvent = {}, onOpenJob = { opened += it })
            }
        }

        onNodeWithText("Request #${washer.code}").performClick()
        assertEquals(listOf(washer.id), opened)
    }
}
