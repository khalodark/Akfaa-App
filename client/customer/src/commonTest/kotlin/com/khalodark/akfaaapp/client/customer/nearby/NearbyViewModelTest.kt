package com.khalodark.akfaaapp.client.customer.nearby

import com.khalodark.akfaaapp.client.data.catalog.CatalogRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogResult
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.NearbyResult
import com.khalodark.akfaaapp.client.data.discovery.NearbySort
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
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
class NearbyViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val washer = ServiceCategory("c-2", "غسالات", "Washer", "washer")
    private val here = GeoPoint(31.95, 35.91)

    private val catalog = object : CatalogRepository {
        override suspend fun categories() = CatalogResult.Loaded(listOf(washer))
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(repository: FakeDiscoveryRepository, location: GeoPoint? = here) =
        NearbyViewModel(repository, catalog, CustomerLocation { location })

    private val khaled = technician("p-1", "Khaled", distanceM = 1_200, rating = 4.8, open = true, verified = true)
    private val mahmoud = technician("p-2", "Mahmoud", distanceM = 2_000, rating = 4.4, open = true, verified = false)
    private val yousef = technician("p-3", "Yousef", distanceM = 3_100, rating = 4.6, open = false, verified = true)

    @Test
    fun `nothing is searched until a service is chosen`() = runTest {
        val repository = FakeDiscoveryRepository()
        val vm = viewModel(repository)
        advanceUntilIdle()

        assertEquals(NearbyUiState(), vm.uiState.value)
        assertEquals(emptyList(), repository.searches)
    }

    @Test
    fun `choosing a service searches around the customer nearest first`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Loaded(listOf(khaled, mahmoud))))
        val vm = viewModel(repository)

        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()

        assertEquals(listOf(Triple(here, "c-2", NearbySort.DISTANCE)), repository.searches)
        assertEquals(washer, vm.uiState.value.category)
        assertEquals(NearbyResults.Loaded(listOf(khaled, mahmoud)), vm.uiState.value.results)
    }

    @Test
    fun `the open now and top rated and verified filters narrow the list without searching again`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Loaded(listOf(khaled, mahmoud, yousef))))
        val vm = viewModel(repository)
        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()

        vm.onEvent(NearbyEvent.Toggle(NearbyFilter.OpenNow))
        assertEquals(listOf(khaled, mahmoud), vm.uiState.value.shown)
        vm.onEvent(NearbyEvent.Toggle(NearbyFilter.TopRated))
        assertEquals(listOf(khaled), vm.uiState.value.shown)
        vm.onEvent(NearbyEvent.Toggle(NearbyFilter.OpenNow))
        vm.onEvent(NearbyEvent.Toggle(NearbyFilter.Verified))
        assertEquals(listOf(khaled, yousef), vm.uiState.value.shown)
        assertEquals(1, repository.searches.size)
    }

    @Test
    fun `turning nearest off sorts by rating from the backend`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Loaded(listOf(khaled)), NearbyResult.Loaded(listOf(khaled))))
        val vm = viewModel(repository)
        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()

        vm.onEvent(NearbyEvent.Toggle(NearbyFilter.Nearest))
        advanceUntilIdle()

        assertEquals(NearbySort.RATING, repository.searches.last().third)
        assertEquals(false, NearbyFilter.Nearest in vm.uiState.value.filters)
    }

    @Test
    fun `a failed search can be retried`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Failed(DiscoveryError.NoConnection), NearbyResult.Loaded(listOf(khaled))))
        val vm = viewModel(repository)
        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()
        assertEquals(NearbyResults.Failed(DiscoveryError.NoConnection), vm.uiState.value.results)

        vm.onEvent(NearbyEvent.Retry)
        advanceUntilIdle()

        assertEquals(NearbyResults.Loaded(listOf(khaled)), vm.uiState.value.results)
    }

    @Test
    fun `without a location nothing is searched and the customer is told`() = runTest {
        val repository = FakeDiscoveryRepository()
        val vm = viewModel(repository, location = null)

        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()

        assertEquals(NearbyResults.NoLocation, vm.uiState.value.results)
        assertEquals(emptyList(), repository.searches)
    }

    @Test
    fun `opening a technician keeps the list and closing goes back to it`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Loaded(listOf(khaled))))
        val vm = viewModel(repository)
        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()

        vm.onEvent(NearbyEvent.Open(khaled))
        assertEquals(khaled, vm.uiState.value.opened)
        vm.onEvent(NearbyEvent.CloseProfile)
        assertEquals(null, vm.uiState.value.opened)
        assertEquals(NearbyResults.Loaded(listOf(khaled)), vm.uiState.value.results)
    }

    @Test
    fun `the visit form opens over the profile and closing the profile closes both`() = runTest {
        val repository = FakeDiscoveryRepository(nearby = listOf(NearbyResult.Loaded(listOf(khaled))))
        val vm = viewModel(repository)
        vm.onEvent(NearbyEvent.Choose("c-2"))
        advanceUntilIdle()
        vm.onEvent(NearbyEvent.Open(khaled))

        vm.onEvent(NearbyEvent.RequestVisit)
        assertEquals(true, vm.uiState.value.requesting)
        vm.onEvent(NearbyEvent.CloseRequest)
        assertEquals(false, vm.uiState.value.requesting)
        assertEquals(khaled, vm.uiState.value.opened)

        vm.onEvent(NearbyEvent.RequestVisit)
        vm.onEvent(NearbyEvent.CloseProfile)
        assertEquals(false, vm.uiState.value.requesting)
        assertEquals(null, vm.uiState.value.opened)
    }
}
