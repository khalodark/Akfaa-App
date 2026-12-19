package com.khalodark.akfaaapp.client.customer.chat

import com.khalodark.akfaaapp.client.data.chat.RealtimeChannel
import com.khalodark.akfaaapp.client.data.chat.RealtimeEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** A live channel the test drives; [listeners] counts the screens collecting it. */
class FakeRealtimeChannel : RealtimeChannel {
    private val flow = MutableSharedFlow<RealtimeEvent>()

    val listeners get() = flow.subscriptionCount.value

    suspend fun emit(event: RealtimeEvent) = flow.emit(event)

    override fun events(): Flow<RealtimeEvent> = flow
}
