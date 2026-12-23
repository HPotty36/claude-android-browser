package dev.agentbrowser.bookmarks

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import dev.agentbrowser.data.AppDatabase
import dev.agentbrowser.data.ImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [folder] is the path of the folder it is in, "" at the top level. [pinnedAt] is 0 unless it is on the start page. */
data class Bookmark(
    val id: Long,
    val title: String,
    val url: String,
    val folder: String,
    val createdAt: Long = 0,
    val pinnedAt: Long = 0,
) {
    val pinned: Boolean get() = pinnedAt > 0
}

/** What a deletion took away, so it can be put back as it was. */
data class Removal(val bookmarks: List<Bookmark>, val folders: List<String>) {
    val isEmpty: Boolean get() = bookmarks.isEmpty() && folders.isEmpty()
}

class BookmarkRepository(private val db: AppDatabase) {
    private val writeMutex = Mutex()
    private val _all = MutableStateFlow(loadBookmarks())
    /** Every bookmark, in the order it was added. */
    val all: StateFlow<List<Bookmark>> = _all

    private val _folders = MutableStateFlow(loadFolders())
    /** Every folder's path, empty ones included. */
    val folders: StateFlow<List<String>> = _folders

    private fun loadBookmarks(): List<Bookmark> =
        db.readableDatabase.rawQuery(
            "SELECT id, substr(title, 1, $MAX_BOOKMARK_TITLE), substr(url, 1, $MAX_BOOKMARK_URL), " +
                "substr(folder, 1, $MAX_BOOKMARK_FOLDER), created_at, pinned_at FROM bookmarks ORDER BY id",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(Bookmark(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getLong(5)))
            }
        }

    private fun loadFolders(): List<String> =
        db.readableDatabase.rawQuery("SELECT substr(path, 1, $MAX_BOOKMARK_FOLDER) FROM folders ORDER BY path", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val path = c.getString(0)
                    if (path.isNotEmpty()) add(path)
                }
            }
        }

    private fun reload() {
        _all.value = loadBookmarks()
        _folders.value = loadFolders()
    }

    /** Runs [block] in one serialized transaction, then publishes the result. */
    private suspend fun <T> write(block: SQLiteDatabase.() -> T): T = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            val database = db.writableDatabase
            database.beginTransaction()
            try {
                database.block().also { database.setTransactionSuccessful() }
            } finally {
                database.endTransaction()
                reload()
            }
        }
    }

    private fun SQLiteDatabase.addFolder(path: String) {
        val clean = cleanFolderPath(path, MAX_BOOKMARK_FOLDER)
        ancestorsOf(clean).forEach { insertWithOnConflict("folders", null, ContentValues().apply { put("path", it) }, SQLiteDatabase.CONFLICT_IGNORE) }
    }

    private fun SQLiteDatabase.insert(title: String, url: String, folder: String, pinnedAt: Long = 0, ensureFolder: Boolean = true): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty() || cleanUrl.length > MAX_BOOKMARK_URL) return false
        val cleanFolder = cleanFolderPath(folder, MAX_BOOKMARK_FOLDER)
        val cleanTitle = title.trim().ifEmpty { cleanUrl }.take(MAX_BOOKMARK_TITLE)
        if (ensureFolder) addFolder(cleanFolder)
        val values = ContentValues().apply {
            put("title", cleanTitle)
            put("url", cleanUrl)
            put("folder", cleanFolder)
            put("created_at", System.currentTimeMillis())
            put("pinned_at", pinnedAt)
        }
        return insertWithOnConflict("bookmarks", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    /** Adds bookmarks whose URL is not saved yet; the rest are counted as skipped. */
    suspend fun import(items: List<ParsedBookmark>): ImportResult = write {
        val uniqueFolders = buildSet {
            items.forEach { addAll(ancestorsOf(cleanFolderPath(it.folder, MAX_BOOKMARK_FOLDER))) }
        }
        uniqueFolders.forEach {
            insertWithOnConflict("folders", null, ContentValues().apply { put("path", it) }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        val added = items.count { insert(it.title, it.url, it.folder, ensureFolder = false) }
        ImportResult(added, items.size - added)
    }

    /** False when the URL is already bookmarked. */
    suspend fun add(title: String, url: String, folder: String = "", pinned: Boolean = false): Boolean = write {
        insert(title.trim().ifEmpty { url }, url, folder, if (pinned) System.currentTimeMillis() else 0)
    }

    private fun SQLiteDatabase.pinnedAt(id: Long): Long? =
        rawQuery("SELECT pinned_at FROM bookmarks WHERE id = ?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    /** When a bookmark is pinned: kept if it already was, so the start page keeps its order. */
    private fun pinTime(current: Long, pinned: Boolean) = if (!pinned) 0 else if (current > 0) current else System.currentTimeMillis()

    /** Changes a saved bookmark's title, folder and whether it is on the start page. A blank title is left as it was. */
    suspend fun update(id: Long, title: String, folder: String, pinned: Boolean) = write {
        val current = pinnedAt(id) ?: return@write
        val cleanFolder = cleanFolderPath(folder, MAX_BOOKMARK_FOLDER)
        addFolder(cleanFolder)
        val values = ContentValues().apply {
            if (title.isNotBlank()) put("title", title.trim().take(MAX_BOOKMARK_TITLE))
            put("folder", cleanFolder)
            put("pinned_at", pinTime(current, pinned))
        }
        update("bookmarks", values, "id = ?", arrayOf(id.toString()))
    }

    /** Puts a bookmark on the start page, after the ones already there, or takes it off. */
    suspend fun setPinned(id: Long, pinned: Boolean) = write {
        val current = pinnedAt(id) ?: return@write
        update("bookmarks", ContentValues().apply { put("pinned_at", pinTime(current, pinned)) }, "id = ?", arrayOf(id.toString()))
    }

    /** Moves bookmarks into [folder]. */
    suspend fun move(ids: Collection<Long>, folder: String) = write {
        val cleanFolder = cleanFolderPath(folder, MAX_BOOKMARK_FOLDER)
        addFolder(cleanFolder)
        ids.forEach { update("bookmarks", ContentValues().apply { put("folder", cleanFolder) }, "id = ?", arrayOf(it.toString())) }
    }

    private fun SQLiteDatabase.folderExists(path: String): Boolean =
        rawQuery("SELECT 1 FROM folders WHERE path = ? LIMIT 1", arrayOf(path)).use { it.moveToFirst() }

    /** A new folder in [parent]; null when the name is empty or a folder there already has it. */
    suspend fun createFolder(parent: String, name: String): String? {
        val path = childPath(parent, cleanFolderName(name) ?: return null)
        if (path.length > MAX_BOOKMARK_FOLDER) return null
        return write {
            if (folderExists(path)) return@write null
            addFolder(path)
            path
        }
    }

    /** Gives a folder another name, with everything in it; null when the name is empty or already taken there. */
    suspend fun renameFolder(path: String, name: String): String? {
        if (path.isEmpty()) return null
        val renamed = childPath(parentOf(path), cleanFolderName(name) ?: return null)
        if (renamed == path) return path
        if (renamed.length > MAX_BOOKMARK_FOLDER) return null
        return write {
            if (folderExists(renamed)) return@write null
            val inside = loadFolders().filter { isWithin(it, path) }
            inside.forEach { delete("folders", "path = ?", arrayOf(it)) }
            inside.forEach { addFolder(movedPath(it, path, renamed)) }
            loadBookmarks().filter { isWithin(it.folder, path) }.forEach {
                update("bookmarks", ContentValues().apply { put("folder", movedPath(it.folder, path, renamed)) }, "id = ?", arrayOf(it.id.toString()))
            }
            renamed
        }
    }

    /**
     * Deletes a folder and the folders in it. Their bookmarks are deleted too, or with [keepBookmarks] moved up to
     * the folder it was in.
     */
    suspend fun deleteFolder(path: String, keepBookmarks: Boolean): Removal {
        if (path.isEmpty()) return Removal(emptyList(), emptyList())
        return write {
            val folders = loadFolders().filter { isWithin(it, path) }
            val bookmarks = loadBookmarks().filter { isWithin(it.folder, path) }
            folders.forEach { delete("folders", "path = ?", arrayOf(it)) }
            bookmarks.forEach {
                if (keepBookmarks) {
                    update("bookmarks", ContentValues().apply { put("folder", parentOf(path)) }, "id = ?", arrayOf(it.id.toString()))
                } else {
                    delete("bookmarks", "id = ?", arrayOf(it.id.toString()))
                }
            }
            Removal(bookmarks, folders)
        }
    }

    suspend fun delete(id: Long): Removal = deleteMany(listOf(id))

    suspend fun deleteMany(ids: Collection<Long>): Removal = write {
        val wanted = ids.toSet()
        val bookmarks = loadBookmarks().filter { it.id in wanted }
        bookmarks.forEach { delete("bookmarks", "id = ?", arrayOf(it.id.toString())) }
        Removal(bookmarks, emptyList())
    }

    suspend fun deleteByUrl(url: String) = write {
        delete("bookmarks", "url = ?", arrayOf(url))
    }

    /** Puts back what a deletion took away: the folders, and each bookmark as it was, where it was. */
    suspend fun restore(removal: Removal) = write {
        removal.folders.forEach { addFolder(it) }
        removal.bookmarks.forEach {
            addFolder(it.folder)
            val values = ContentValues().apply {
                put("id", it.id)
                put("title", it.title)
                put("url", it.url)
                put("folder", it.folder)
                put("created_at", it.createdAt)
                put("pinned_at", it.pinnedAt)
            }
            insertWithOnConflict("bookmarks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }
}
