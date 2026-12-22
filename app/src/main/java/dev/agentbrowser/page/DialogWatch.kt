package dev.agentbrowser.page

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select

/**
 * The questions a page has on screen for the user. While an alert or a confirm is open the page's scripts stand
 * still, so it cannot answer the browser either; giving up on it then would have Claude do the same thing twice.
 */
class DialogWatch {
    private val open = MutableStateFlow(0)
    private val count = AtomicInteger()

    val isOpen: Boolean get() = open.value > 0
    /** How many there have been so far. */
    val shown: Int get() = count.get()

    fun opened() {
        count.incrementAndGet()
        open.update { it + 1 }
    }

    fun answered() = open.update { (it - 1).coerceAtLeast(0) }

    /**
     * What [block] comes to, or null when it has nothing after [timeoutMs] with no question on screen. The time
     * starts over once the user has answered.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun <T : Any> within(timeoutMs: Long, block: suspend CoroutineScope.() -> T): T? = coroutineScope {
        val work = async(block = block)
        val expiry = async { open.transformLatest { if (it == 0) { delay(timeoutMs); emit(Unit) } }.first() }
        select<T?> {
            work.onAwait { it }
            expiry.onAwait { null }
        }.also { coroutineContext.cancelChildren() }
    }
}
