package com.khalodark.akfaaapp.client.customer.chat

import com.khalodark.akfaaapp.client.data.chat.ChatPage
import com.khalodark.akfaaapp.client.data.chat.RealtimeEvent
import com.khalodark.akfaaapp.client.data.chat.SendResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val realtime = FakeRealtimeChannel()
    private val now = Instant.parse("2026-12-14T08:20:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }
    private var ids = 0
    private val newId = { "m-new-${++ids}" }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun vm(repository: FakeChatRepository) = ChatViewModel(repository, realtime, clock, newId)

    @Test
    fun `the whole chat is read page by page`() = runTest {
        val repository = FakeChatRepository(
            pages = listOf(ChatPage.Loaded(listOf(chatMessage("m-1")), nextCursor = "m-1"), ChatPage.Loaded(listOf(chatMessage("m-2", mine = true)), nextCursor = null)),
        )
        val vm = vm(repository)

        vm.show("j-1")
        advanceUntilIdle()

        assertEquals(listOf("read j-1 after null", "read j-1 after m-1"), repository.calls)
        assertEquals(listOf(ChatLine(chatMessage("m-1")), ChatLine(chatMessage("m-2", mine = true))), vm.uiState.value.lines)
        assertEquals(false, vm.uiState.value.loading)
    }

    @Test
    fun `a chat that cannot be read says so and can be read again`() = runTest {
        val repository = FakeChatRepository(pages = listOf(ChatPage.Failed, ChatPage.Loaded(listOf(chatMessage("m-1")), null)))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.failed)

        vm.onEvent(ChatEvent.Reload)
        advanceUntilIdle()

        assertEquals(false, vm.uiState.value.failed)
        assertEquals(1, vm.uiState.value.lines.size)
    }

    @Test
    fun `a typed message shows at once and is replaced by the stored one`() = runTest {
        val stored = chatMessage("m-new-1", mine = true, text = "Second floor")
        val repository = FakeChatRepository(pages = listOf(ChatPage.Loaded(emptyList(), null)), sends = listOf(SendResult.Sent(stored)))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(ChatEvent.Type("  Second floor "))
        vm.onEvent(ChatEvent.Send)
        assertEquals("", vm.uiState.value.draft)
        assertEquals(LineStatus.SENDING, vm.uiState.value.lines.single().status)
        advanceUntilIdle()

        assertEquals(listOf(ChatLine(stored)), vm.uiState.value.lines)
        assertEquals("send j-1 m-new-1 Second floor", repository.calls.last())
    }

    @Test
    fun `blank or too long text is not sent`() = runTest {
        val repository = FakeChatRepository(pages = listOf(ChatPage.Loaded(emptyList(), null)))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(ChatEvent.Type("   "))
        vm.onEvent(ChatEvent.Send)
        vm.onEvent(ChatEvent.Type("x".repeat(2001)))
        assertTrue(vm.uiState.value.tooLong)
        vm.onEvent(ChatEvent.Send)
        advanceUntilIdle()

        assertEquals(listOf("read j-1 after null"), repository.calls)
        assertTrue(vm.uiState.value.lines.isEmpty())
    }

    @Test
    fun `a message not delivered is kept and sent again with the same id`() = runTest {
        val stored = chatMessage("m-new-1", mine = true, text = "Hi")
        val repository = FakeChatRepository(pages = listOf(ChatPage.Loaded(emptyList(), null)), sends = listOf(SendResult.Offline, SendResult.Sent(stored)))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()
        vm.onEvent(ChatEvent.Type("Hi"))
        vm.onEvent(ChatEvent.Send)
        advanceUntilIdle()
        assertEquals(LineStatus.NOT_SENT, vm.uiState.value.lines.single().status)

        vm.onEvent(ChatEvent.Retry("m-new-1"))
        advanceUntilIdle()

        assertEquals(listOf("send j-1 m-new-1 Hi", "send j-1 m-new-1 Hi"), repository.calls.drop(1))
        assertEquals(listOf(ChatLine(stored)), vm.uiState.value.lines)
    }

    @Test
    fun `a message the backend refuses is marked and not sent again`() = runTest {
        val repository = FakeChatRepository(pages = listOf(ChatPage.Loaded(emptyList(), null)), sends = listOf(SendResult.Refused))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()
        vm.onEvent(ChatEvent.Type("Hi"))
        vm.onEvent(ChatEvent.Send)
        advanceUntilIdle()

        vm.onEvent(ChatEvent.Retry("m-new-1"))
        advanceUntilIdle()

        assertEquals(LineStatus.REFUSED, vm.uiState.value.lines.single().status)
        assertEquals(1, repository.calls.count { it.startsWith("send") })
    }

    @Test
    fun `live messages for this job are added once and others are ignored`() = runTest {
        val repository = FakeChatRepository(pages = listOf(ChatPage.Loaded(listOf(chatMessage("m-1")), null)))
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()

        realtime.emit(RealtimeEvent.NewMessage("j-1", chatMessage("m-2")))
        realtime.emit(RealtimeEvent.NewMessage("j-1", chatMessage("m-2")))
        realtime.emit(RealtimeEvent.NewMessage("j-9", chatMessage("m-3")))
        advanceUntilIdle()

        assertEquals(listOf("m-1", "m-2"), vm.uiState.value.lines.map { it.message.id })
    }

    @Test
    fun `after a reconnect what came after the last message is read`() = runTest {
        val repository = FakeChatRepository(
            pages = listOf(ChatPage.Loaded(listOf(chatMessage("m-1")), null), ChatPage.Loaded(listOf(chatMessage("m-2")), null)),
        )
        val vm = vm(repository)
        vm.show("j-1")
        advanceUntilIdle()

        realtime.emit(RealtimeEvent.Connected)
        advanceUntilIdle()

        assertEquals("read j-1 after m-1", repository.calls.last())
        assertEquals(listOf("m-1", "m-2"), vm.uiState.value.lines.map { it.message.id })
    }

    @Test
    fun `leaving the job stops listening and clears the chat`() = runTest {
        val vm = vm(FakeChatRepository(pages = listOf(ChatPage.Loaded(listOf(chatMessage("m-1")), null))))
        vm.show("j-1")
        advanceUntilIdle()

        vm.leave()
        advanceUntilIdle()

        assertEquals(0, realtime.listeners)
        assertEquals(ChatState(), vm.uiState.value)
    }
}
