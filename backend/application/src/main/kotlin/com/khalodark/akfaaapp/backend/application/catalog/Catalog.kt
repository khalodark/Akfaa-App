package com.khalodark.akfaaapp.backend.application.catalog

import kotlin.uuid.Uuid

/** A service customers can book (DATABASE.md `service_categories`); names in each app language. */
data class ServiceCategory(val id: Uuid, val nameAr: String, val nameEn: String, val iconKey: String)

/** Reads the service catalog. */
interface ServiceCategoryRepository {
    /** Categories customers may book now: active, not deleted, in display order. */
    suspend fun offered(): List<ServiceCategory>
}

/** Lists the bookable service categories for the customer and provider apps (`GET /categories`). */
class ListServiceCategories(private val categories: ServiceCategoryRepository) {
    suspend operator fun invoke(): List<ServiceCategory> = categories.offered()
}
