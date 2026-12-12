package com.khalodark.akfaaapp.client.data.catalog

/** A bookable service as the apps show it; [iconKey] picks the drawn icon. */
data class ServiceCategory(val id: String, val nameAr: String, val nameEn: String, val iconKey: String) {
    /** The name in the app language: Arabic, otherwise English (Hebrew names come with the Israel expansion). */
    fun name(arabic: Boolean): String = if (arabic) nameAr else nameEn
}

/** The answer to a catalog read. */
sealed interface CatalogResult {
    data class Loaded(val categories: List<ServiceCategory>) : CatalogResult
    data object Failed : CatalogResult
}

/** The service catalog (`GET /categories`). */
interface CatalogRepository {
    /** The bookable categories in display order. */
    suspend fun categories(): CatalogResult
}
