package com.khalodark.akfaaapp.client.data.chat

import org.koin.dsl.module

/** Koin module of job chat and the realtime channel. Needs the network module. */
val chatDataModule = module {
    single<ChatRepository> { RemoteChatRepository(get()) }
}
