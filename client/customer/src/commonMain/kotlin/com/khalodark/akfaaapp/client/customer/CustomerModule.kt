package com.khalodark.akfaaapp.client.customer

import com.khalodark.akfaaapp.client.customer.booking.JobDetailViewModel
import com.khalodark.akfaaapp.client.customer.booking.RequestVisitViewModel
import com.khalodark.akfaaapp.client.customer.chat.ChatViewModel
import com.khalodark.akfaaapp.client.customer.home.HomeViewModel
import com.khalodark.akfaaapp.client.customer.nearby.CustomerLocation
import com.khalodark.akfaaapp.client.customer.nearby.FixedCustomerLocation
import com.khalodark.akfaaapp.client.customer.nearby.NearbyViewModel
import com.khalodark.akfaaapp.client.customer.nearby.TechnicianProfileViewModel
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import kotlin.time.Clock

/** Customer-only ViewModels, the search location and the clock. Needs the jobs, catalog, account, discovery, booking and chat data modules. */
val customerModule = module {
    viewModelOf(::CustomerShellViewModel)
    viewModelOf(::MyRequestsViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::NearbyViewModel)
    viewModelOf(::TechnicianProfileViewModel)
    viewModelOf(::RequestVisitViewModel)
    viewModelOf(::JobDetailViewModel)
    // Built by hand so the message-id generator keeps its default (random UUIDs).
    viewModel { ChatViewModel(get(), get(), get()) }
    single<Clock> { Clock.System }
    // Temporary fixed point in Amman until saved addresses and device location exist.
    single<CustomerLocation> { FixedCustomerLocation() }
}
