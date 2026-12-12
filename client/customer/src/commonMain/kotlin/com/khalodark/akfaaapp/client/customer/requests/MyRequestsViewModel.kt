package com.khalodark.akfaaapp.client.customer.requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.client.data.jobs.JobsError
import com.khalodark.akfaaapp.client.data.jobs.JobsPage
import com.khalodark.akfaaapp.client.data.jobs.JobsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the "My requests" tab shows. */
sealed interface MyRequestsUiState {
    /** The first page is on its way. */
    data object Loading : MyRequestsUiState

    /** The customer has no jobs yet. */
    data object Empty : MyRequestsUiState

    /** The first page failed; the screen offers a retry. */
    data class Failed(val error: JobsError) : MyRequestsUiState

    /**
     * The jobs read so far, newest first. [moreError] is the last refresh or next-page failure: the list
     * already shown stays, and the screen reports the failure next to it.
     */
    data class Loaded(
        val jobs: List<JobSummary>,
        val canLoadMore: Boolean,
        val loadingMore: Boolean = false,
        val refreshing: Boolean = false,
        val moreError: JobsError? = null,
    ) : MyRequestsUiState
}

/** What the customer does on the "My requests" tab. */
sealed interface MyRequestsEvent {
    data object Retry : MyRequestsEvent
    data object Refresh : MyRequestsEvent
    data object LoadMore : MyRequestsEvent
}

/** The customer's job list: first page on start, pull to refresh, and the next page on demand. */
class MyRequestsViewModel(private val jobs: JobsRepository) : ViewModel() {
    private val state = MutableStateFlow<MyRequestsUiState>(MyRequestsUiState.Loading)
    private var cursorOfNextPage: String? = null

    val uiState: StateFlow<MyRequestsUiState> = state.asStateFlow()

    init {
        loadFirstPage()
    }

    /** Handles one user action. */
    fun onEvent(event: MyRequestsEvent) {
        when (event) {
            MyRequestsEvent.Retry -> {
                state.value = MyRequestsUiState.Loading
                loadFirstPage()
            }
            MyRequestsEvent.Refresh -> refresh()
            MyRequestsEvent.LoadMore -> loadMore()
        }
    }

    /** Reads the first page with nothing shown yet (start and retry). */
    private fun loadFirstPage() {
        viewModelScope.launch {
            state.value = when (val page = jobs.myJobs(cursor = null)) {
                is JobsPage.Failed -> MyRequestsUiState.Failed(page.error)
                is JobsPage.Loaded -> page.toFirstState()
            }
        }
    }

    /** Reads the first page again over the list shown; a failure keeps the list. */
    private fun refresh() {
        val shown = state.value as? MyRequestsUiState.Loaded ?: return onEvent(MyRequestsEvent.Retry)
        if (shown.refreshing) return
        state.value = shown.copy(refreshing = true, moreError = null)
        viewModelScope.launch {
            state.value = when (val page = jobs.myJobs(cursor = null)) {
                is JobsPage.Failed -> shown.copy(refreshing = false, moreError = page.error)
                is JobsPage.Loaded -> page.toFirstState()
            }
        }
    }

    /** Appends the next page; a request already running is not repeated. */
    private fun loadMore() {
        val shown = state.value as? MyRequestsUiState.Loaded ?: return
        val cursor = cursorOfNextPage
        if (!shown.canLoadMore || shown.loadingMore || shown.refreshing || cursor == null) return
        state.value = shown.copy(loadingMore = true, moreError = null)
        viewModelScope.launch {
            state.value = when (val page = jobs.myJobs(cursor)) {
                is JobsPage.Failed -> shown.copy(moreError = page.error)
                is JobsPage.Loaded -> {
                    cursorOfNextPage = page.nextCursor
                    MyRequestsUiState.Loaded(shown.jobs + page.items, canLoadMore = page.nextCursor != null)
                }
            }
        }
    }

    /** The state after a first page arrives, remembering where the next page starts. */
    private fun JobsPage.Loaded.toFirstState(): MyRequestsUiState {
        cursorOfNextPage = nextCursor
        return if (items.isEmpty()) MyRequestsUiState.Empty else MyRequestsUiState.Loaded(items, canLoadMore = nextCursor != null)
    }
}
