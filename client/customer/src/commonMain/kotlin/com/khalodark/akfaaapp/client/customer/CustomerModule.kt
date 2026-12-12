package com.khalodark.akfaaapp.client.customer

import com.khalodark.akfaaapp.client.customer.home.HomeViewModel
import com.khalodark.akfaaapp.client.customer.nearby.CustomerLocation
import com.khalodark.akfaaapp.client.customer.nearby.FixedCustomerLocation
import com.khalodark.akfaaapp.client.customer.nearby.NearbyViewModel
import com.khalodark.akfaaapp.client.customer.nearby.TechnicianProfileViewModel
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Customer-only ViewModels and the search location. Needs the jobs, catalog, account and discovery data modules. */
val customerModule = module {
    viewModelOf(::CustomerShellViewModel)
    viewModelOf(::MyRequestsViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::NearbyViewModel)
    viewModelOf(::TechnicianProfileViewModel)
    // Temporary fixed point in Amman until saved addresses and device location exist.
    single<CustomerLocation> { FixedCustomerLocation() }
}
