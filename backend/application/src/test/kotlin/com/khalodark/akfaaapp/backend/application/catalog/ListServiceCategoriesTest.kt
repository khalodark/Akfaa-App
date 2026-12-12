package com.khalodark.akfaaapp.backend.application.catalog

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ListServiceCategoriesTest {

    @Test
    fun `the catalog lists what the repository offers, in its order`() = runTest {
        val fridge = ServiceCategory(Uuid.generateV7(), nameAr = "ثلاجات", nameEn = "Fridge", iconKey = "fridge")
        val washer = ServiceCategory(Uuid.generateV7(), nameAr = "غسالات", nameEn = "Washer", iconKey = "washer")
        val repository = object : ServiceCategoryRepository {
            override suspend fun offered() = listOf(fridge, washer)
        }

        assertEquals(listOf(fridge, washer), ListServiceCategories(repository)())
    }
}
