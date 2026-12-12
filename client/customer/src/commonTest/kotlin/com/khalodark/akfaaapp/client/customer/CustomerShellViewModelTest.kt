package com.khalodark.akfaaapp.client.customer

import kotlin.test.Test
import kotlin.test.assertEquals

class CustomerShellViewModelTest {

    @Test
    fun `the app starts on Home and remembers the chosen tab`() {
        val viewModel = CustomerShellViewModel()
        assertEquals(CustomerTab.Home, viewModel.selectedTab.value)

        viewModel.select(CustomerTab.Requests)

        assertEquals(CustomerTab.Requests, viewModel.selectedTab.value)
    }
}
