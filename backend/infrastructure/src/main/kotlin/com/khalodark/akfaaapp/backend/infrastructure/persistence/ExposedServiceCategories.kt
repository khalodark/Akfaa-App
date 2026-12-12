package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.catalog.ServiceCategory
import com.khalodark.akfaaapp.backend.application.catalog.ServiceCategoryRepository
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

/** Exposed mapping of `service_categories` (V001, seeded by V012); only the columns the catalog reads. */
internal object ServiceCategoriesTable : Table("service_categories") {
    val id = uuid("id")
    val nameAr = text("name_ar")
    val nameEn = text("name_en")
    val iconKey = text("icon_key")
    val sortOrder = integer("sort_order")
    val active = bool("active")
    val deletedAt = timestampWithTimeZone("deleted_at").nullable()

    override val primaryKey = PrimaryKey(id)
}

/** [ServiceCategoryRepository] over PostgreSQL. */
class ExposedServiceCategoryRepository(private val database: Database) : ServiceCategoryRepository {

    override suspend fun offered(): List<ServiceCategory> = suspendTransaction(db = database) {
        ServiceCategoriesTable.selectAll()
            .where { (ServiceCategoriesTable.active eq true) and ServiceCategoriesTable.deletedAt.isNull() }
            .orderBy(ServiceCategoriesTable.sortOrder to SortOrder.ASC, ServiceCategoriesTable.nameEn to SortOrder.ASC)
            .map {
                ServiceCategory(
                    id = it[ServiceCategoriesTable.id],
                    nameAr = it[ServiceCategoriesTable.nameAr],
                    nameEn = it[ServiceCategoriesTable.nameEn],
                    iconKey = it[ServiceCategoriesTable.iconKey],
                )
            }
    }
}
