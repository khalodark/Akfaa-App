package com.khalodark.akfaaapp.client.customer.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.catalog.CatalogRepository
import com.khalodark.akfaaapp.client.data.catalog.CatalogResult
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryRepository
import com.khalodark.akfaaapp.client.data.discovery.NearbyResult
import com.khalodark.akfaaapp.client.data.discovery.NearbySort
import com.khalodark.akfaaapp.client.data.discovery.Technician
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The chips above the list (design page 7). Nearest is the order; the others narrow the list. */
enum class NearbyFilter { OpenNow, TopRated, Nearest, Verified }

/** The search results. */
sealed interface NearbyResults {
    /** No service chosen yet. */
    data object Idle : NearbyResults
    data object Loading : NearbyResults
    data object NoLocation : NearbyResults
    data class Failed(val error: DiscoveryError) : NearbyResults
    data class Loaded(val technicians: List<Technician>) : NearbyResults
}

/**
 * What the Nearby tab shows; [opened] is the technician whose profile is open over the list, and
 * [requesting] puts the Request a visit form over that profile.
 * [categories] is the catalog, for the title and the profile's service names.
 */
data class NearbyUiState(
    val categoryId: String? = null,
    val categories: List<ServiceCategory> = emptyList(),
    val filters: Set<NearbyFilter> = setOf(NearbyFilter.Nearest),
    val results: NearbyResults = NearbyResults.Idle,
    val opened: Technician? = null,
    val requesting: Boolean = false,
) {
    /** The chosen service, once the catalog is read. */
    val category: ServiceCategory?
        get() = categories.firstOrNull { it.id == categoryId }

    /** The loaded technicians that pass the chosen filters, in the backend's order. */
    val shown: List<Technician>
        get() = (results as? NearbyResults.Loaded)?.technicians.orEmpty().filter { technician ->
            (NearbyFilter.OpenNow !in filters || technician.openNow) &&
                (NearbyFilter.TopRated !in filters || (technician.ratingAvg ?: 0.0) >= TOP_RATED) &&
                (NearbyFilter.Verified !in filters || technician.verified)
        }

    private companion object {
        /** The "4.5+" chip. */
        const val TOP_RATED = 4.5
    }
}

/** What the customer does on the Nearby tab. */
sealed interface NearbyEvent {
    /** A service was chosen (from Home); searches again. */
    data class Choose(val categoryId: String) : NearbyEvent
    data class Toggle(val filter: NearbyFilter) : NearbyEvent
    data object Retry : NearbyEvent
    data class Open(val technician: Technician) : NearbyEvent
    data object CloseProfile : NearbyEvent
    data object RequestVisit : NearbyEvent
    data object CloseRequest : NearbyEvent
}

/** Searches registered technicians around the customer for the chosen service. */
class NearbyViewModel(
    private val discovery: DiscoveryRepository,
    private val catalog: CatalogRepository,
    private val location: CustomerLocation,
) : ViewModel() {
    private val state = MutableStateFlow(NearbyUiState())
    private var search: Job? = null

    val uiState: StateFlow<NearbyUiState> = state.asStateFlow()

    /** Handles one user action. */
    fun onEvent(event: NearbyEvent) {
        when (event) {
            is NearbyEvent.Choose -> {
                state.update { it.copy(categoryId = event.categoryId, opened = null, requesting = false) }
                readCatalog()
                search()
            }
            is NearbyEvent.Toggle -> {
                state.update { it.copy(filters = if (event.filter in it.filters) it.filters - event.filter else it.filters + event.filter) }
                if (event.filter == NearbyFilter.Nearest) search()
            }
            NearbyEvent.Retry -> search()
            is NearbyEvent.Open -> state.update { it.copy(opened = event.technician) }
            NearbyEvent.CloseProfile -> state.update { it.copy(opened = null, requesting = false) }
            NearbyEvent.RequestVisit -> state.update { it.copy(requesting = it.opened != null) }
            NearbyEvent.CloseRequest -> state.update { it.copy(requesting = false) }
        }
    }

    /** Reads the catalog once for service names; it is cached by the repository, so this is usually instant. */
    private fun readCatalog() {
        if (state.value.categories.isNotEmpty()) return
        viewModelScope.launch {
            val categories = (catalog.categories() as? CatalogResult.Loaded)?.categories.orEmpty()
            state.update { it.copy(categories = categories) }
        }
    }

    /** Runs the search for the current service and order; a newer search replaces a running one. */
    private fun search() {
        val categoryId = state.value.categoryId ?: return
        val sort = if (NearbyFilter.Nearest in state.value.filters) NearbySort.DISTANCE else NearbySort.RATING
        search?.cancel()
        state.update { it.copy(results = NearbyResults.Loading) }
        search = viewModelScope.launch {
            val point = location.current()
            val results = when {
                point == null -> NearbyResults.NoLocation
                else -> when (val result = discovery.nearby(point, categoryId, sort)) {
                    is NearbyResult.Loaded -> NearbyResults.Loaded(result.technicians)
                    is NearbyResult.Failed -> NearbyResults.Failed(result.error)
                }
            }
            state.update { it.copy(results = results) }
        }
    }
}
