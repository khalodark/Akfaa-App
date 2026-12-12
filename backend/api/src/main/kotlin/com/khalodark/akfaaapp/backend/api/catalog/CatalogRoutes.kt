package com.khalodark.akfaaapp.backend.api.catalog

import com.khalodark.akfaaapp.backend.api.auth.ACCESS_TOKEN_AUTH
import com.khalodark.akfaaapp.backend.application.catalog.ListServiceCategories
import com.khalodark.akfaaapp.shared.apicontract.catalog.CategoryListResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.ServiceCategoryDto
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/**
 * `GET /api/v1/categories` (API.md §2, Catalog). Both names are sent, so switching the app language
 * needs no new request.
 */
fun Route.catalogRoutes(listCategories: ListServiceCategories) {
    route("/api/v1") {
        authenticate(ACCESS_TOKEN_AUTH) {
            get("/categories") {
                val items = listCategories().map { ServiceCategoryDto(it.id.toString(), it.nameAr, it.nameEn, it.iconKey) }
                call.respond(CategoryListResponse(items))
            }
        }
    }
}
