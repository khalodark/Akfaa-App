package com.khalodark.akfaaapp.client.data.booking

import org.koin.dsl.module

/** Koin module of booking and job actions. Needs the network module. */
val bookingDataModule = module {
    single<BookingRepository> { RemoteBookingRepository(get()) }
}
