package com.khalodark.akfaaapp.client.customer.requests

import com.khalodark.akfaaapp.client.data.jobs.JobsError
import com.khalodark.akfaaapp.client.data.jobs.JobsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MyRequestsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the list shows loading until the first page arrives`() = runTest(dispatcher) {
        val viewModel = MyRequestsViewModel(FakeJobsRepository(JobsPage.Loaded(listOf(summary("1")), nextCursor = null)))

        assertEquals(MyRequestsUiState.Loading, viewModel.uiState.value)
        advanceUntilIdle()
        assertEquals(MyRequestsUiState.Loaded(listOf(summary("1")), canLoadMore = false), viewModel.uiState.value)
    }

    @Test
    fun `a customer without jobs sees the empty state`() = runTest(dispatcher) {
        val viewModel = MyRequestsViewModel(FakeJobsRepository(JobsPage.Loaded(emptyList(), nextCursor = null)))
        advanceUntilIdle()

        assertEquals(MyRequestsUiState.Empty, viewModel.uiState.value)
    }

    @Test
    fun `a failed first load shows the error and retry loads again`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(JobsPage.Failed(JobsError.NoConnection), JobsPage.Loaded(listOf(summary("1")), nextCursor = null))
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()
        assertEquals(MyRequestsUiState.Failed(JobsError.NoConnection), viewModel.uiState.value)

        viewModel.onEvent(MyRequestsEvent.Retry)
        assertEquals(MyRequestsUiState.Loading, viewModel.uiState.value)
        advanceUntilIdle()

        assertEquals(MyRequestsUiState.Loaded(listOf(summary("1")), canLoadMore = false), viewModel.uiState.value)
    }

    @Test
    fun `loading more appends the next page with the cursor`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(listOf(summary("2")), nextCursor = "c-1"),
            JobsPage.Loaded(listOf(summary("1")), nextCursor = null),
        )
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()
        assertEquals(MyRequestsUiState.Loaded(listOf(summary("2")), canLoadMore = true), viewModel.uiState.value)

        viewModel.onEvent(MyRequestsEvent.LoadMore)
        assertEquals(MyRequestsUiState.Loaded(listOf(summary("2")), canLoadMore = true, loadingMore = true), viewModel.uiState.value)
        advanceUntilIdle()

        assertEquals(MyRequestsUiState.Loaded(listOf(summary("2"), summary("1")), canLoadMore = false), viewModel.uiState.value)
        assertEquals(listOf(null, "c-1"), jobs.cursors)
    }

    @Test
    fun `asking for more twice while a page is loading reads it once`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(listOf(summary("2")), nextCursor = "c-1"),
            JobsPage.Loaded(listOf(summary("1")), nextCursor = null),
        )
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()

        viewModel.onEvent(MyRequestsEvent.LoadMore)
        viewModel.onEvent(MyRequestsEvent.LoadMore)
        advanceUntilIdle()

        assertEquals(listOf(null, "c-1"), jobs.cursors)
    }

    @Test
    fun `a failed next page keeps the jobs already shown and reports the error`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(listOf(summary("2")), nextCursor = "c-1"),
            JobsPage.Failed(JobsError.Unavailable),
        )
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()

        viewModel.onEvent(MyRequestsEvent.LoadMore)
        advanceUntilIdle()

        assertEquals(
            MyRequestsUiState.Loaded(listOf(summary("2")), canLoadMore = true, moreError = JobsError.Unavailable),
            viewModel.uiState.value,
        )
    }

    @Test
    fun `refreshing reads the first page again and replaces the list`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(listOf(summary("1")), nextCursor = null),
            JobsPage.Loaded(listOf(summary("3"), summary("1")), nextCursor = null),
        )
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()

        viewModel.onEvent(MyRequestsEvent.Refresh)
        assertEquals(MyRequestsUiState.Loaded(listOf(summary("1")), canLoadMore = false, refreshing = true), viewModel.uiState.value)
        advanceUntilIdle()

        assertEquals(MyRequestsUiState.Loaded(listOf(summary("3"), summary("1")), canLoadMore = false), viewModel.uiState.value)
        assertEquals(listOf<String?>(null, null), jobs.cursors)
    }

    @Test
    fun `a failed refresh keeps the list and reports the error`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(JobsPage.Loaded(listOf(summary("1")), nextCursor = null), JobsPage.Failed(JobsError.NoConnection))
        val viewModel = MyRequestsViewModel(jobs)
        advanceUntilIdle()

        viewModel.onEvent(MyRequestsEvent.Refresh)
        advanceUntilIdle()

        assertEquals(
            MyRequestsUiState.Loaded(listOf(summary("1")), canLoadMore = false, moreError = JobsError.NoConnection),
            viewModel.uiState.value,
        )
    }
}
