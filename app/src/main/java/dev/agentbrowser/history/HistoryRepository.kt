package dev.agentbrowser.history

import android.content.ContentValues
import android.database.Cursor
import dev.agentbrowser.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The most of a title kept; a page can name itself at any length. */
private const val MAX_TITLE = 300

/** Titles are cut here too: 0.12.0 kept them whole, and Android cannot read back a row that is too large. */
private const val COLUMNS = "url, substr(title, 1, $MAX_TITLE), visited_at, visits"

/** The pages visited in normal tabs, newest first; only the most recent [maxEntries] are kept. */
class HistoryRepository(private val db: AppDatabase, private val maxEntries: Int = 20_000) {
    private val _changes = MutableStateFlow(0)
    /** Goes up whenever the history changes, so a screen showing it knows to read it again. */
    val changes: StateFlow<Int> = _changes
    private val writeMutex = Mutex()
    /** Titles that arrived just before their [record] coroutine ran, bounded so it cannot grow unbounded. */
    private val pendingTitles = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > 32
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
    private fun changed() = _changes.update { it + 1 }

    private fun Cursor.entries(): List<HistoryEntry> = use { c ->
        buildList { while (c.moveToNext()) add(HistoryEntry(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3))) }
    }

    /** A visit to [url]: listed again at the top, and counted. */
    suspend fun record(url: String, at: Long = System.currentTimeMillis()) = writeMutex.withLock {
        io {
            val database = db.writableDatabase
            val bufferedTitle = pendingTitles.remove(url)
            database.beginTransaction()
            try {
                database.execSQL("UPDATE history SET visited_at = ?, visits = visits + 1 WHERE url = ?", arrayOf<Any>(at, url))
                val updated = database.compileStatement("SELECT changes()").use { it.simpleQueryForLong() }
                if (updated == 0L) {
                    database.insert("history", null, ContentValues().apply {
                        put("url", url)
                        if (bufferedTitle != null) put("title", bufferedTitle)
                        put("visited_at", at)
                        put("visits", 1)
                    })
                    val count = database.compileStatement("SELECT COUNT(*) FROM history").use { it.simpleQueryForLong() }
                    val excess = count - maxEntries
                    if (excess > 0) {
                        database.execSQL(
                            "DELETE FROM history WHERE rowid IN (SELECT rowid FROM history ORDER BY visited_at ASC LIMIT ?)",
                            arrayOf<Any>(excess),
                        )
                    }
                } else if (bufferedTitle != null) {
                    database.update("history", ContentValues().apply { put("title", bufferedTitle) }, "url = ?", arrayOf(url))
                }
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
            changed()
        }
    }

    /** The title [url] turned out to have; a page not in the history stays out of it. */
    suspend fun setTitle(url: String, title: String) = writeMutex.withLock {
        io {
            val clean = title.take(MAX_TITLE)
            val rows = db.writableDatabase.update("history", ContentValues().apply { put("title", clean) }, "url = ?", arrayOf(url))
            if (rows > 0) {
                pendingTitles.remove(url)
                changed()
            } else if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                pendingTitles[url] = clean
            }
        }
    }

    /** Which of [urls] have been visited, for showing links to them as visited. */
    suspend fun visited(urls: List<String>): BooleanArray = io {
        if (urls.isEmpty()) return@io BooleanArray(0)
        val known = urls.chunked(500).flatMap { part ->
            val marks = part.joinToString(",") { "?" }
            db.readableDatabase.rawQuery("SELECT url FROM history WHERE url IN ($marks)", part.toTypedArray()).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
        }.toSet()
        BooleanArray(urls.size) { urls[it] in known }
    }

    suspend fun recent(limit: Int): List<HistoryEntry> = io {
        db.readableDatabase.rawQuery(
            "SELECT $COLUMNS FROM history ORDER BY visited_at DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).entries()
    }

    /** Pages whose title or address has [query] in it, newest first; letters match whatever their case. */
    suspend fun search(query: String, limit: Int): List<HistoryEntry> = io {
        val pattern = "%" + query.trim().take(MAX_QUERY).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        db.readableDatabase.rawQuery(
            "SELECT $COLUMNS FROM history WHERE title LIKE ? ESCAPE '\\' OR url LIKE ? ESCAPE '\\' " +
                "ORDER BY visited_at DESC LIMIT ?",
            arrayOf(pattern, pattern, limit.toString()),
        ).entries()
    }

    suspend fun delete(url: String) = writeMutex.withLock {
        io {
            pendingTitles.remove(url)
            db.writableDatabase.delete("history", "url = ?", arrayOf(url))
            changed()
        }
    }

    suspend fun clear() = writeMutex.withLock {
        io {
            pendingTitles.clear()
            db.writableDatabase.delete("history", null, null)
            changed()
        }
    }
}
