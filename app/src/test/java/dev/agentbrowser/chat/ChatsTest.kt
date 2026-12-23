package dev.agentbrowser.chat

import dev.agentbrowser.agent.FakeClaudeClient
import dev.agentbrowser.agent.FakePageDriver
import dev.agentbrowser.agent.loop
import dev.agentbrowser.agent.text
import dev.agentbrowser.agent.toolUse
import dev.agentbrowser.ui.Ko
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsTest {
    private val driver = FakePageDriver().apply { labels[1] = "결제하기" }

    /** Conversations in which Claude asks to press a button that needs the user's word first. */
    private fun TestScope.chats() = Chats {
        ChatViewModel(loop(FakeClaudeClient({ toolUse("tu_1", "click", """{"ref":1}""") }, { text("끝") }), driver), backgroundScope) { Ko }
    }

    @Test fun normalAndPrivateTabsHaveConversationsOfTheirOwn() = runTest(UnconfinedTestDispatcher()) {
        val chats = chats()
        assertNotSame(chats.of(private = true), chats.of(private = false))
        assertSame(chats.of(private = true), chats.of(private = true))
    }

    @Test fun movingToTheOtherKindOfTabStopsClaude() = runTest(UnconfinedTestDispatcher()) {
        val chats = chats()
        val private = chats.of(private = true)
        private.send("결제해줘")
        assertTrue(private.running.value)
        chats.movedTo(private = false)
        assertFalse(private.running.value)
        assertNull(private.pendingConfirm.value)
        assertEquals(ChatItem.Notice(Ko.stoppedForTab), private.items.value.last())
        assertEquals(emptyList<Int>(), driver.clicks)
    }

    @Test fun movingBetweenTabsOfOneKindLeavesClaudeAtWork() = runTest(UnconfinedTestDispatcher()) {
        val chats = chats()
        val private = chats.of(private = true)
        private.send("결제해줘")
        chats.movedTo(private = true)
        assertTrue(private.running.value)
        private.answerConfirm(true)
        assertEquals(listOf(1), driver.clicks)
    }

    @Test fun closingTheLastPrivateTabForgetsOnlyThePrivateConversation() = runTest(UnconfinedTestDispatcher()) {
        val chats = chats()
        listOf(true, false).forEach { chats.of(it).send("결제해줘") }
        chats.forgetPrivate()
        assertEquals(emptyList<ChatItem>(), chats.of(private = true).items.value)
        assertEquals(ChatItem.User("결제해줘"), chats.of(private = false).items.value.first())
    }
}
