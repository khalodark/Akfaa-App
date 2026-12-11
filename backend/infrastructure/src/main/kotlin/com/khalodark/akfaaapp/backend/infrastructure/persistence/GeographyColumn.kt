package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ColumnType
import org.jetbrains.exposed.v1.core.Table
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * PostGIS `geography(Point, 4326)` as a [GeoPoint], without the PostGIS JDBC extension: values are
 * written as EWKT through `ST_GeogFromText(?)` and read from the hex EWKB PostgreSQL returns.
 */
internal class GeographyPointColumnType : ColumnType<GeoPoint>() {
    override fun sqlType() = "geography(Point, 4326)"

    override fun valueFromDB(value: Any): GeoPoint = when (value) {
        is GeoPoint -> value
        else -> parseEwkbHex(value.toString())
    }

    override fun notNullValueToDB(value: GeoPoint): Any = "SRID=4326;POINT(${value.longitude} ${value.latitude})"

    override fun parameterMarker(value: GeoPoint?) = if (value == null) "?" else "ST_GeogFromText(?)"

    private companion object {
        const val LITTLE_ENDIAN: Byte = 1
        const val SRID_FLAG = 0x20000000
        const val TYPE_MASK = 0x0FFFFFFF
        const val POINT = 1

        /** Reads a 2-D point from (E)WKB hex, as PostgreSQL returns geography values. */
        fun parseEwkbHex(hex: String): GeoPoint {
            val bytes = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            val buffer = ByteBuffer.wrap(bytes)
            buffer.order(if (buffer.get() == LITTLE_ENDIAN) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
            val type = buffer.getInt()
            require(type and TYPE_MASK == POINT) { "Only points are stored as GeoPoint" }
            if (type and SRID_FLAG != 0) buffer.getInt()
            val longitude = buffer.getDouble()
            val latitude = buffer.getDouble()
            return GeoPoint(latitude, longitude)
        }
    }
}

/** A nullable-capable PostGIS point column. */
internal fun Table.geographyPoint(name: String): Column<GeoPoint> = registerColumn(name, GeographyPointColumnType())
