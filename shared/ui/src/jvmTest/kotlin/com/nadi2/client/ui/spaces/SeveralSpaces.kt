package com.nadi2.client.ui.spaces

import com.nadi2.client.ui.FakeHome
import java.awt.EventQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * The home of a person in the Spaces called [names], the first of them the one the server opens
 * when none is named. Each has one bot, called after it ("Work bot"), but for those in [empty].
 */
internal fun FakeHome.hasSpaces(vararg names: String, empty: Set<String> = emptySet()) {
    fun bot(name: String) = FakeHome.bot("${idOf(name)}-bot", "$name bot").replace("\"spaceId\":\"home\"", "\"spaceId\":\"${idOf(name)}\"")
    val spaces = names.mapIndexed { at, name ->
        val bots = if (name in empty) "" else bot(name)
        """{"id":"${idOf(name)}","name":"$name","isDefault":${at == 0},"hasContent":${name !in empty},"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[$bots]}"""
    }
    answer("/spaces", """{"current":{"id":"${idOf(names[0])}","name":"${names[0]}","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${spaces.joinToString(",")}]}""")
}

/** The id [hasSpaces] gives the Space called [name]. */
internal fun idOf(name: String) = name.lowercase().replace(' ', '-')

/** An answer that waits until the test lets it go. */
internal class Held(private val body: String) : (String) -> Pair<Int, String> {
    private val gate = CountDownLatch(1)

    override fun invoke(sent: String): Pair<Int, String> {
        gate.await(20, TimeUnit.SECONDS)
        return 200 to body
    }

    fun letGo() = gate.countDown()
}

/** One main thread, as the app has: an answer that comes while the page is drawn waits for it. */
internal object OneMainThread : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
}
