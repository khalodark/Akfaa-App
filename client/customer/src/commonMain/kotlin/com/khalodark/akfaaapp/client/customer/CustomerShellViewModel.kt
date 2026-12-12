package com.khalodark.akfaaapp.client.customer

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds the chosen bottom-bar tab, so it survives the recomposition a language switch causes. */
class CustomerShellViewModel : ViewModel() {
    private val selected = MutableStateFlow(CustomerTab.Home)

    val selectedTab: StateFlow<CustomerTab> = selected.asStateFlow()

    /** Shows [tab]. */
    fun select(tab: CustomerTab) {
        selected.value = tab
    }
}
