package com.khalodark.akfaaapp.client.customer

import com.khalodark.akfaaapp.client.customer.requests.MyRequestsViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Customer-only ViewModels. Needs the jobs data module. */
val customerModule = module {
    viewModelOf(::CustomerShellViewModel)
    viewModelOf(::MyRequestsViewModel)
}
