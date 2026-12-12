package com.khalodark.akfaaapp.client.customer

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds the chosen bottom-bar tab, so it survives the recomposition a language switch causes. */
class CustomerShellViewModel : ViewModel() {
    private val selected = MutableStateFlow(CustomerTab.Home)

    val selectedTab: StateFlow<CustomerTab> = selected.asStateFlow()

    private val openJob = MutableStateFlow<String?>(null)

    /** The job shown over My requests, or null for the list. */
    val openJobId: StateFlow<String?> = openJob.asStateFlow()

    /** Shows [tab]. */
    fun select(tab: CustomerTab) {
        selected.value = tab
    }

    /** Shows job [id] on the Requests tab (from Home, a new booking or the list). */
    fun openJob(id: String) {
        openJob.value = id
        selected.value = CustomerTab.Requests
    }

    /** Goes back from the job to the list. */
    fun closeJob() {
        openJob.value = null
    }
}
