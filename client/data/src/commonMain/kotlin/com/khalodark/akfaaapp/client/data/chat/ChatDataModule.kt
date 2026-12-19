package com.khalodark.akfaaapp.client.data.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/** Koin module of job chat and the realtime channel. Needs the network module. */
val chatDataModule = module {
    single<ChatRepository> { RemoteChatRepository(get()) }
    // The channel's own scope: it lives as long as the app, the socket only while a screen listens.
    single<RealtimeChannel> { WebSocketRealtimeChannel(get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
}
