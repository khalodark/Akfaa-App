package com.khalodark.akfaaapp.client.data.jobs

import org.koin.dsl.module

/** Koin module of the jobs data layer. Needs the network module. */
val jobsDataModule = module {
    single<JobsRepository> { RemoteJobsRepository(get()) }
}
