package com.khalodark.akfaaapp.client.customer.nearby

import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.ProfileResult
import com.khalodark.akfaaapp.client.data.discovery.TechnicianProfile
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
class TechnicianProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val profile = TechnicianProfile(
        id = "p-1", displayName = "Khaled Nasser", bio = null, yearsExperience = 9, verified = true, travelRadiusM = 10_000,
        categoryIds = listOf("c-2"), hours = emptyList(), ratingAvg = 4.8, ratingCount = 126, reviews = emptyList(), visitFee = null,
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the profile is read once for the technician shown`() = runTest {
        val repository = FakeDiscoveryRepository(profiles = listOf(ProfileResult.Loaded(profile)))
        val vm = TechnicianProfileViewModel(repository)

        vm.show("p-1")
        vm.show("p-1")
        assertEquals(TechnicianProfileState.Loading, vm.uiState.value)
        advanceUntilIdle()

        assertEquals(TechnicianProfileState.Loaded(profile), vm.uiState.value)
        assertEquals(listOf("p-1"), repository.profileReads)
    }

    @Test
    fun `a failure can be retried and a gone technician is reported`() = runTest {
        val repository = FakeDiscoveryRepository(profiles = listOf(ProfileResult.Failed(DiscoveryError.NoConnection), ProfileResult.NotFound))
        val vm = TechnicianProfileViewModel(repository)

        vm.show("p-1")
        advanceUntilIdle()
        assertEquals(TechnicianProfileState.Failed(DiscoveryError.NoConnection), vm.uiState.value)

        vm.retry()
        advanceUntilIdle()
        assertEquals(TechnicianProfileState.Gone, vm.uiState.value)
    }
}
