package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.discovery.Review
import com.khalodark.akfaaapp.backend.application.discovery.SearchArea
import com.khalodark.akfaaapp.backend.application.discovery.WorkingHours
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Nearby search and public profiles against a scratch PostgreSQL + PostGIS database. */
class JdbcProviderDirectoryTest {
    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val directory = JdbcProviderDirectory(database.dataSource)

    private val washer = "01938a00-0000-7000-8000-000000000002"
    private val fridge = "01938a00-0000-7000-8000-000000000001"
    private val home = GeoPoint(31.9539, 35.9106)

    /** Monday 2026-12-14, 11:00 in Amman. */
    private val monday11 = Instant.parse("2026-12-14T09:00:00Z")

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    /** A provider [metresEast] of home, offering [category]. */
    private fun provider(
        name: String,
        metresEast: Int,
        status: String = "ACTIVE",
        category: String = washer,
        travelRadiusM: Int = 10_000,
        verified: Boolean = false,
    ): Uuid {
        val id = Uuid.generateV7()
        val lng = home.longitude + metresEast / 94_400.0 // about 94.4 km per degree of longitude at 32° N
        execute(
            "INSERT INTO providers (id, type, display_name, status, base_location, travel_radius_m, verified_badge, years_experience, bio) VALUES " +
                "('$id', 'FREELANCER', '$name', '$status', ST_SetSRID(ST_MakePoint($lng, ${home.latitude}), 4326)::geography, $travelRadiusM, $verified, 9, 'Bio of $name')",
        )
        execute("INSERT INTO provider_services (provider_id, category_id) VALUES ('$id', '$category')")
        return id
    }

    private fun area(radiusM: Int = 10_000) = SearchArea(home, Uuid.parse(washer), radiusM, monday11)

    @Test
    fun `only live providers offering the service within the radius are found, with their distance`() = runTest {
        val near = provider("Near", 1_000, verified = true)
        provider("Far", 15_000)
        provider("Pending", 500, status = "PENDING_APPROVAL")
        provider("Fridge only", 700, category = fridge)

        val found = directory.nearby(area())

        assertEquals(listOf("Near"), found.map { it.displayName })
        assertEquals(near, found.single().id)
        assertTrue(found.single().distanceM in 950..1_050, "distance ${found.single().distanceM}")
        assertTrue(found.single().verified)
    }

    @Test
    fun `a provider who does not travel that far is not found`() = runTest {
        provider("Short trips", 3_000, travelRadiusM = 2_000)
        provider("Long trips", 3_000, travelRadiusM = 5_000)

        assertEquals(listOf("Long trips"), directory.nearby(area()).map { it.displayName })
    }

    @Test
    fun `ratings and opening hours are read in Jordan time`() = runTest {
        val open = provider("Open", 1_000)
        val closed = provider("Closed", 1_200)
        val away = provider("Away", 1_400)
        // ISO weekday 1 = Monday; 11:00 local is inside 09:00–18:00 and outside 14:00–20:00.
        execute("INSERT INTO provider_working_hours (provider_id, weekday, opens_at, closes_at) VALUES ('$open', 1, '09:00', '18:00'), ('$closed', 1, '14:00', '20:00'), ('$away', 1, '09:00', '18:00')")
        execute("INSERT INTO provider_time_off (provider_id, starts_at, ends_at) VALUES ('$away', '2026-12-14T00:00:00Z', '2026-12-15T00:00:00Z')")
        rate(open, 5, 4)

        val byName = directory.nearby(area()).associateBy { it.displayName }

        assertEquals(true, byName.getValue("Open").openNow)
        assertEquals(false, byName.getValue("Closed").openNow)
        assertEquals(false, byName.getValue("Away").openNow)
        assertEquals(4.5, byName.getValue("Open").ratingAvg)
        assertEquals(2, byName.getValue("Open").ratingCount)
        assertNull(byName.getValue("Closed").ratingAvg)
    }

    @Test
    fun `the public profile has services, hours and the latest reviews but nothing private`() = runTest {
        val id = provider("Khaled", 1_000, verified = true)
        execute("INSERT INTO provider_working_hours (provider_id, weekday, opens_at, closes_at) VALUES ('$id', 6, '09:00', '18:00'), ('$id', 1, '10:00', '17:30')")
        rate(id, 4, 5)

        val profile = directory.find(id)!!

        assertEquals("Khaled", profile.displayName)
        assertEquals(ProviderType.FREELANCER, profile.type)
        assertEquals("Bio of Khaled", profile.bio)
        assertEquals(9, profile.yearsExperience)
        assertEquals(10_000, profile.travelRadiusM)
        assertEquals(listOf(Uuid.parse(washer)), profile.categoryIds)
        assertEquals(listOf(WorkingHours(1, "10:00", "17:30"), WorkingHours(6, "09:00", "18:00")), profile.hours)
        assertEquals(4.5, profile.ratingAvg)
        assertEquals(listOf(5, 4), profile.reviews.map(Review::stars))
    }

    @Test
    fun `providers who are not live have no public profile`() = runTest {
        assertNull(directory.find(provider("Pending", 500, status = "PENDING_APPROVAL")))
        assertNull(directory.find(Uuid.generateV7()))
    }

    private var raters = 0

    /** Adds one PAID job and a customer rating per star value, oldest first. */
    private fun rate(provider: Uuid, vararg stars: Int) {
        stars.forEachIndexed { index, value ->
            val customer = Uuid.generateV7()
            val job = Uuid.generateV7()
            raters++
            execute("INSERT INTO users (id, phone_e164) VALUES ('$customer', '+9627900${raters.toString().padStart(5, '0')}')")
            execute("INSERT INTO jobs (id, public_code, customer_id, provider_id, category_id, status) VALUES ('$job', 'AK-R$raters', '$customer', '$provider', '$washer', 'PAID')")
            execute(
                "INSERT INTO ratings (job_id, rater_user_id, ratee_kind, ratee_id, stars, comment, created_at) VALUES " +
                    "('$job', '$customer', 'PROVIDER', '$provider', $value, 'Good', '2026-12-0${index + 1}T10:00:00Z')",
            )
        }
    }
}
