package dev.agentbrowser.history

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

/** What the engine tells the browser about visits, kept in [history]; private tabs keep nothing. */
class BrowsingHistory(private val history: HistoryRepository, private val scope: CoroutineScope) : GeckoSession.HistoryDelegate {
    override fun onVisited(session: GeckoSession, url: String, lastVisitedURL: String?, flags: Int): GeckoResult<Boolean> {
        if (!shouldRecord(url, flags, session.settings.usePrivateMode)) return GeckoResult.fromValue(false)
        scope.launch { history.record(url) }
        return GeckoResult.fromValue(true)
    }

    override fun getVisited(session: GeckoSession, urls: Array<out String>): GeckoResult<BooleanArray> {
        if (session.settings.usePrivateMode) return GeckoResult.fromValue(BooleanArray(urls.size))
        val result = GeckoResult<BooleanArray>()
        scope.launch {
            result.complete(runCatching { history.visited(urls.toList()) }.getOrElse { BooleanArray(urls.size) })
        }
        return result
    }
}
