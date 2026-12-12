package com.khalodark.akfaaapp.backend.application.discovery

import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ViewProviderProfileTest {
    private val khaled = PublicProvider(
        id = Uuid.generateV7(),
        displayName = "Khaled Nasser",
        type = ProviderType.FREELANCER,
        bio = "Washers and fridges.",
        yearsExperience = 9,
        verified = true,
        travelRadiusM = 10_000,
        categoryIds = listOf(Uuid.parse("01938a00-0000-7000-8000-000000000002")),
        hours = listOf(WorkingHours(weekday = 6, opens = "09:00", closes = "18:00")),
        ratingAvg = 4.8,
        ratingCount = 126,
        reviews = emptyList(),
    )
    private val profiles = object : PublicProviders {
        override suspend fun find(id: Uuid) = khaled.takeIf { it.id == id }
    }
    private val settings = object : PlatformSettingsRepository {
        override suspend fun load() = JobWorld.DEFAULT_SETTINGS
    }
    private val view = ViewProviderProfile(profiles, settings)
    private val world = JobWorld()

    @Test
    fun `a live provider's profile comes with the platform visit fee`() = runTest {
        assertEquals(ProfileResult.Found(ProviderProfile(khaled, visitFee = Money(5_000))), view(world.customer, khaled.id))
    }

    @Test
    fun `an unknown or not live provider has no profile`() = runTest {
        assertEquals(ProfileResult.NotFound, view(world.customer, Uuid.generateV7()))
    }

    @Test
    fun `only the customer app reads provider profiles`() = runTest {
        assertEquals(ProfileResult.Forbidden, view(world.freelancerOwner, khaled.id))
    }
}
