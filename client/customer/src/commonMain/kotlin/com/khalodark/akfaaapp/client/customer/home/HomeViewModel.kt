package com.khalodark.akfaaapp.client.customer.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.account.AccountRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogResult
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.client.data.jobs.JobsPage
import com.khalodark.akfaaapp.client.data.jobs.JobsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The "Choose a service" grid's state. */
sealed interface ServicesState {
    data object Loading : ServicesState
    data object Failed : ServicesState
    data class Loaded(val categories: List<ServiceCategory>) : ServicesState
}

/**
 * What Home shows (design page 5): the greeting, the services and the newest unfinished job. A missing
 * name or job simply leaves that part out; only the services have an error state.
 */
data class HomeUiState(
    val firstName: String? = null,
    val services: ServicesState = ServicesState.Loading,
    val activeJob: JobSummary? = null,
)

/** What the customer does on Home. */
sealed interface HomeEvent {
    /** Home came into view; the active job is read again. */
    data object Shown : HomeEvent
    data object RetryServices : HomeEvent
}

/** Loads Home: name, catalog and active job in parallel. */
class HomeViewModel(
    private val catalog: CatalogRepository,
    private val jobs: JobsRepository,
    private val account: AccountRepository,
) : ViewModel() {
    private val state = MutableStateFlow(HomeUiState())
    private var readingJobs = false

    val uiState: StateFlow<HomeUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            val name = account.displayName()?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
            state.update { it.copy(firstName = name) }
        }
        loadServices()
        readActiveJob()
    }

    /** Handles one user action. */
    fun onEvent(event: HomeEvent) {
        when (event) {
            HomeEvent.Shown -> readActiveJob()
            HomeEvent.RetryServices -> {
                state.update { it.copy(services = ServicesState.Loading) }
                loadServices()
            }
        }
    }

    private fun loadServices() {
        viewModelScope.launch {
            val services = when (val result = catalog.categories()) {
                is CatalogResult.Loaded -> ServicesState.Loaded(result.categories)
                CatalogResult.Failed -> ServicesState.Failed
            }
            state.update { it.copy(services = services) }
        }
    }

    /** Reads the first page of jobs; skipped while a read is running (the first Shown meets the start-up read). */
    private fun readActiveJob() {
        if (readingJobs) return
        readingJobs = true
        viewModelScope.launch {
            val page = jobs.myJobs(cursor = null)
            if (page is JobsPage.Loaded) {
                state.update { it.copy(activeJob = page.items.firstOrNull { job -> !job.status.isTerminal }) }
            }
            readingJobs = false
        }
    }
}
