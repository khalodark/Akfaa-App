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

    @Test
    fun `opening a job shows it on the Requests tab until it is closed`() {
        val viewModel = CustomerShellViewModel()

        viewModel.openJob("j-1")
        assertEquals(CustomerTab.Requests, viewModel.selectedTab.value)
        assertEquals("j-1", viewModel.openJobId.value)

        viewModel.closeJob()
        assertEquals(null, viewModel.openJobId.value)
    }
}
