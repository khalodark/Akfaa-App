package com.khalodark.akfaaapp.client.customer.home

import com.khalodark.akfaaapp.client.customer.requests.FakeJobsRepository
import com.khalodark.akfaaapp.client.customer.requests.summary
import com.khalodark.akfaaapp.client.data.account.AccountRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogResult
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.jobs.JobsError
import com.khalodark.akfaaapp.client.data.jobs.JobsPage
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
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
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val fridge = ServiceCategory("c-1", "ثلاجات", "Fridge", "fridge")

    /** Answers catalog reads from a queue. */
    private class FakeCatalog(vararg answers: CatalogResult) : CatalogRepository {
        private val queue = ArrayDeque(answers.toList())
        override suspend fun categories() = queue.removeFirst()
    }

    private class FakeAccount(private val name: String?) : AccountRepository {
        override suspend fun displayName() = name
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        catalog: CatalogRepository = FakeCatalog(CatalogResult.Loaded(listOf(fridge))),
        jobs: FakeJobsRepository = FakeJobsRepository(JobsPage.Loaded(emptyList(), nextCursor = null)),
        name: String? = "Ahmad Saleh",
    ) = HomeViewModel(catalog, jobs, FakeAccount(name))

    @Test
    fun `home starts loading and then shows the first name and the services`() = runTest(dispatcher) {
        val home = viewModel()
        assertEquals(HomeUiState(), home.uiState.value)

        advanceUntilIdle()

        assertEquals(HomeUiState(firstName = "Ahmad", services = ServicesState.Loaded(listOf(fridge))), home.uiState.value)
    }

    @Test
    fun `without a name the greeting has none`() = runTest(dispatcher) {
        val home = viewModel(name = null)
        advanceUntilIdle()

        assertNull(home.uiState.value.firstName)
    }

    @Test
    fun `the newest unfinished job is shown as the active job`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(
                listOf(summary("3", JobStatus.CANCELLED_BY_CUSTOMER), summary("2", JobStatus.ON_THE_WAY), summary("1", JobStatus.SCHEDULED)),
                nextCursor = null,
            ),
        )
        val home = viewModel(jobs = jobs)
        advanceUntilIdle()

        assertEquals(summary("2", JobStatus.ON_THE_WAY), home.uiState.value.activeJob)
    }

    @Test
    fun `finished jobs and a failed job read leave no active job card`() = runTest(dispatcher) {
        val finished = viewModel(jobs = FakeJobsRepository(JobsPage.Loaded(listOf(summary("1", JobStatus.PAID)), nextCursor = null)))
        val failed = viewModel(jobs = FakeJobsRepository(JobsPage.Failed(JobsError.NoConnection)))
        advanceUntilIdle()

        assertNull(finished.uiState.value.activeJob)
        assertNull(failed.uiState.value.activeJob)
    }

    @Test
    fun `failed services can be retried`() = runTest(dispatcher) {
        val home = viewModel(catalog = FakeCatalog(CatalogResult.Failed, CatalogResult.Loaded(listOf(fridge))))
        advanceUntilIdle()
        assertEquals(ServicesState.Failed, home.uiState.value.services)

        home.onEvent(HomeEvent.RetryServices)
        assertEquals(ServicesState.Loading, home.uiState.value.services)
        advanceUntilIdle()

        assertEquals(ServicesState.Loaded(listOf(fridge)), home.uiState.value.services)
    }

    @Test
    fun `coming back to home reads the active job again`() = runTest(dispatcher) {
        val jobs = FakeJobsRepository(
            JobsPage.Loaded(emptyList(), nextCursor = null),
            JobsPage.Loaded(listOf(summary("1", JobStatus.REQUESTED)), nextCursor = null),
        )
        val home = viewModel(jobs = jobs)
        advanceUntilIdle()
        assertNull(home.uiState.value.activeJob)

        home.onEvent(HomeEvent.Shown)
        advanceUntilIdle()

        assertEquals(summary("1", JobStatus.REQUESTED), home.uiState.value.activeJob)
    }
}
