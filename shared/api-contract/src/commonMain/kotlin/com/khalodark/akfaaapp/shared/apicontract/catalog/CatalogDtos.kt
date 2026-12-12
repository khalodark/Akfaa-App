package com.khalodark.akfaaapp.shared.apicontract.catalog

import kotlinx.serialization.Serializable

/** One bookable service; the app shows the name in its own language and draws the icon from [iconKey]. */
@Serializable
data class ServiceCategoryDto(val id: String, val nameAr: String, val nameEn: String, val iconKey: String)

/** `GET /categories`: the bookable services in display order. */
@Serializable
data class CategoryListResponse(val items: List<ServiceCategoryDto>)
