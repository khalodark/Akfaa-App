package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.discovery.NearbyProvider
import com.khalodark.akfaaapp.backend.application.discovery.ProviderSearch
import com.khalodark.akfaaapp.backend.application.discovery.PublicProvider
import com.khalodark.akfaaapp.backend.application.discovery.PublicProviders
import com.khalodark.akfaaapp.backend.application.discovery.Review
import com.khalodark.akfaaapp.backend.application.discovery.SearchArea
import com.khalodark.akfaaapp.backend.application.discovery.WorkingHours
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import javax.sql.DataSource
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/**
 * Read-only provider queries for customers, in plain SQL because they lean on PostGIS: the nearby
 * search (ST_DWithin on the base location, also within the provider's own travel radius) and public
 * profiles. App ratings are averaged live from `ratings`; opening hours are checked in Asia/Amman.
 */
class JdbcProviderDirectory(private val dataSource: DataSource) : ProviderSearch, PublicProviders {

    override suspend fun nearby(area: SearchArea): List<NearbyProvider> = read { connection ->
        connection.prepareStatement(NEARBY_SQL).use { statement ->
            statement.setDouble(1, area.point.longitude)
            statement.setDouble(2, area.point.latitude)
            statement.setTimestamp(3, area.now.toTimestamp())
            statement.setTimestamp(4, area.now.toTimestamp())
            statement.setObject(5, java.util.UUID.fromString(area.categoryId.toString()))
            statement.setInt(6, area.radiusM)
            statement.executeQuery().use { rows ->
                buildList {
                    while (rows.next()) {
                        add(
                            NearbyProvider(
                                id = rows.uuid("id"),
                                displayName = rows.getString("display_name"),
                                verified = rows.getBoolean("verified_badge"),
                                yearsExperience = rows.intOrNull("years_experience"),
                                distanceM = rows.getInt("distance_m"),
                                ratingAvg = rows.doubleOrNull("rating_avg"),
                                ratingCount = rows.getInt("rating_count"),
                                openNow = rows.getBoolean("open_now"),
                            ),
                        )
                    }
                }
            }
        }
    }

    override suspend fun find(id: Uuid): PublicProvider? = read { connection ->
        val javaId = java.util.UUID.fromString(id.toString())
        val base = connection.prepareStatement(PROFILE_SQL).use { statement ->
            statement.setObject(1, javaId)
            statement.executeQuery().use { rows -> if (rows.next()) rows.toProfile(id) else null }
        } ?: return@read null
        base.copy(
            categoryIds = connection.list("SELECT category_id FROM provider_services WHERE provider_id = ? ORDER BY category_id", javaId) { it.uuid("category_id") },
            hours = connection.list(
                "SELECT weekday, to_char(opens_at, 'HH24:MI') AS opens, to_char(closes_at, 'HH24:MI') AS closes " +
                    "FROM provider_working_hours WHERE provider_id = ? ORDER BY weekday, opens_at",
                javaId,
            ) { WorkingHours(it.getInt("weekday"), it.getString("opens"), it.getString("closes")) },
            reviews = connection.list(
                "SELECT stars, tags, comment, created_at FROM ratings WHERE ratee_kind = 'PROVIDER' AND ratee_id = ? " +
                    "ORDER BY created_at DESC LIMIT $REVIEWS_SHOWN",
                javaId,
            ) { rows ->
                @Suppress("UNCHECKED_CAST")
                val tags = (rows.getArray("tags").array as Array<String>).toList()
                Review(rows.getInt("stars"), tags, rows.getString("comment"), rows.getTimestamp("created_at").toInstant().toKotlinInstant())
            },
        )
    }

    private fun ResultSet.toProfile(id: Uuid) = PublicProvider(
        id = id,
        displayName = getString("display_name"),
        type = ProviderType.valueOf(getString("type")),
        bio = getString("bio"),
        yearsExperience = intOrNull("years_experience"),
        verified = getBoolean("verified_badge"),
        travelRadiusM = intOrNull("travel_radius_m"),
        categoryIds = emptyList(),
        hours = emptyList(),
        ratingAvg = doubleOrNull("rating_avg"),
        ratingCount = getInt("rating_count"),
        reviews = emptyList(),
    )

    private suspend fun <T> read(block: (Connection) -> T): T = withContext(Dispatchers.IO) {
        dataSource.connection.use { connection ->
            connection.isReadOnly = true
            block(connection)
        }
    }

    private fun <T> Connection.list(sql: String, id: java.util.UUID, read: (ResultSet) -> T): List<T> =
        prepareStatement(sql).use { statement ->
            statement.setObject(1, id)
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(read(rows)) } }
        }

    private fun ResultSet.uuid(column: String) = Uuid.parse(getObject(column).toString())
    private fun ResultSet.intOrNull(column: String) = getInt(column).takeUnless { wasNull() }
    private fun ResultSet.doubleOrNull(column: String) = getDouble(column).takeUnless { wasNull() }
    private fun Instant.toTimestamp() = Timestamp.from(toJavaInstant())

    private companion object {
        const val REVIEWS_SHOWN = 10

        /** Most results a search returns until paging is built. */
        const val SEARCH_LIMIT = 100

        /** App ratings per provider, averaged live. */
        const val RATINGS = "(SELECT ratee_id, avg(stars)::float8 AS rating_avg, count(*)::int AS rating_count " +
            "FROM ratings WHERE ratee_kind = 'PROVIDER' GROUP BY ratee_id)"

        /** Parameters: lng, lat, now, now, categoryId, radius. */
        val NEARBY_SQL = """
            SELECT p.id, p.display_name, p.verified_badge, p.years_experience,
                   round(ST_Distance(p.base_location, here.g))::int AS distance_m,
                   r.rating_avg, coalesce(r.rating_count, 0) AS rating_count,
                   (EXISTS (SELECT 1 FROM provider_working_hours h
                            WHERE h.provider_id = p.id
                              AND h.weekday = extract(isodow FROM local.t)::int
                              AND local.t::time >= h.opens_at AND local.t::time < h.closes_at)
                    AND NOT EXISTS (SELECT 1 FROM provider_time_off o
                                    WHERE o.provider_id = p.id AND local.at >= o.starts_at AND local.at < o.ends_at)) AS open_now
            FROM providers p
            CROSS JOIN (SELECT ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography AS g) here
            CROSS JOIN (SELECT ?::timestamptz AT TIME ZONE 'Asia/Amman' AS t, ?::timestamptz AS at) local
            LEFT JOIN $RATINGS r ON r.ratee_id = p.id
            WHERE p.status = 'ACTIVE' AND p.deleted_at IS NULL AND p.base_location IS NOT NULL
              AND EXISTS (SELECT 1 FROM provider_services s WHERE s.provider_id = p.id AND s.category_id = ?)
              AND ST_DWithin(p.base_location, here.g, ?)
              AND (p.travel_radius_m IS NULL OR ST_DWithin(p.base_location, here.g, p.travel_radius_m))
            LIMIT $SEARCH_LIMIT
        """.trimIndent()

        /** Parameter: provider id. */
        val PROFILE_SQL = """
            SELECT p.display_name, p.type, p.bio, p.years_experience, p.verified_badge, p.travel_radius_m,
                   r.rating_avg, coalesce(r.rating_count, 0) AS rating_count
            FROM providers p
            LEFT JOIN $RATINGS r ON r.ratee_id = p.id
            WHERE p.id = ? AND p.status = 'ACTIVE' AND p.deleted_at IS NULL
        """.trimIndent()
    }
}
