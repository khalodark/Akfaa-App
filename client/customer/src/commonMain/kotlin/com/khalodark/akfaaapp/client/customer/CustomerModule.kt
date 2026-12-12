package com.khalodark.akfaaapp.client.customer

import com.khalodark.akfaaapp.client.customer.home.HomeViewModel
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Customer-only ViewModels. Needs the jobs, catalog and account data modules. */
val customerModule = module {
    viewModelOf(::CustomerShellViewModel)
    viewModelOf(::MyRequestsViewModel)
    viewModelOf(::HomeViewModel)
}
