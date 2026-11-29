package dev.agentbrowser.bookmarks

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.data.AppDatabase
import dev.agentbrowser.data.ImportResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookmarkRepositoryTest {
    private val db = AppDatabase(InstrumentationRegistry.getInstrumentation().targetContext, name = null)
    private val repo = BookmarkRepository(db)

    @After fun close() = db.close()

    private val a = ParsedBookmark("A", "https://a.com/", "북마크바")
    private val b = ParsedBookmark("B", "https://b.com/", "북마크바/개발")

    @Test fun importStoresBookmarks() = runBlocking {
        assertEquals(ImportResult(added = 2, skipped = 0), repo.import(listOf(a, b)))
        assertEquals(listOf("A" to "북마크바", "B" to "북마크바/개발"), repo.all.value.map { it.title to it.folder })
    }

    @Test fun importSkipsExistingUrl() = runBlocking {
        repo.import(listOf(a, b))
        assertEquals(ImportResult(added = 0, skipped = 2), repo.import(listOf(a, b)))
        assertEquals(2, repo.all.value.size)
    }

    @Test fun importDedupesWithinFile() = runBlocking {
        assertEquals(ImportResult(added = 1, skipped = 1), repo.import(listOf(a, a.copy(title = "A again"))))
    }

    @Test fun addAndDelete() = runBlocking {
        assertTrue(repo.add("C", "https://c.com/"))
        assertFalse(repo.add("C dup", "https://c.com/"))
        val saved = repo.all.value.single()
        assertEquals("" to "https://c.com/", saved.folder to saved.url)
        repo.delete(saved.id)
        assertEquals(emptyList<Bookmark>(), repo.all.value)
    }

    @Test fun restoreBringsBackFolder() = runBlocking {
        repo.import(listOf(b))
        val saved = repo.all.value.single()
        repo.restore(repo.delete(saved.id))
        assertEquals(listOf(saved), repo.all.value)
    }

    @Test fun importedFoldersAndTheFoldersAboveThemAreListed() = runBlocking {
        repo.import(listOf(b))
        assertEquals(listOf("북마크바", "북마크바/개발"), repo.folders.value)
    }

    @Test fun anEmptyFolderStays() = runBlocking {
        assertEquals("읽을거리", repo.createFolder("", " 읽을거리 "))
        assertEquals("읽을거리/뉴스", repo.createFolder("읽을거리", "뉴스"))
        assertNull(repo.createFolder("", "읽을거리"))
        assertNull(repo.createFolder("", "  "))
        assertEquals(listOf("읽을거리", "읽을거리/뉴스"), repo.folders.value)
    }

    @Test fun aBookmarkCanBeAddedStraightIntoAFolderAndPinned() = runBlocking {
        assertTrue(repo.add("C", "https://c.com/", folder = "일/참고", pinned = true))
        val saved = repo.all.value.single()
        assertEquals("일/참고", saved.folder)
        assertTrue(saved.pinned)
        assertEquals(listOf("일", "일/참고"), repo.folders.value)
    }

    @Test fun manyBookmarksMoveAndComeBackTogether() = runBlocking {
        repo.import(listOf(a, b, ParsedBookmark("C", "https://c.com/", "")))
        val ids = repo.all.value.take(2).map { it.id }
        repo.move(ids, "보관")
        assertEquals(listOf("보관", "보관", ""), repo.all.value.map { it.folder })
        val removal = repo.deleteMany(ids)
        assertEquals(listOf("https://c.com/"), repo.all.value.map { it.url })
        repo.restore(removal)
        assertEquals(listOf("A", "B", "C"), repo.all.value.map { it.title })
    }

    @Test fun renamingAFolderCarriesItsBookmarksAndFolders() = runBlocking {
        repo.import(listOf(a, b))
        assertEquals("즐겨찾기", repo.renameFolder("북마크바", "즐겨찾기"))
        assertEquals(listOf("즐겨찾기", "즐겨찾기/개발"), repo.folders.value)
        assertEquals(listOf("즐겨찾기", "즐겨찾기/개발"), repo.all.value.map { it.folder })
    }

    @Test fun aFolderCannotTakeTheNameOfAnotherBesideIt() = runBlocking {
        repo.createFolder("", "가")
        repo.createFolder("", "나")
        assertNull(repo.renameFolder("가", "나"))
        assertEquals(listOf("가", "나"), repo.folders.value)
    }

    @Test fun deletingAFolderWithItsBookmarksCanBeUndone() = runBlocking {
        repo.import(listOf(a, b, ParsedBookmark("C", "https://c.com/", "")))
        val removal = repo.deleteFolder("북마크바", keepBookmarks = false)
        assertEquals(listOf("C"), repo.all.value.map { it.title })
        assertEquals(emptyList<String>(), repo.folders.value)
        repo.restore(removal)
        assertEquals(listOf("A" to "북마크바", "B" to "북마크바/개발", "C" to ""), repo.all.value.map { it.title to it.folder })
        assertEquals(listOf("북마크바", "북마크바/개발"), repo.folders.value)
    }

    @Test fun deletingAFolderCanKeepItsBookmarksOneLevelUp() = runBlocking {
        repo.import(listOf(a, b))
        val removal = repo.deleteFolder("북마크바/개발", keepBookmarks = true)
        assertEquals(listOf("북마크바", "북마크바"), repo.all.value.map { it.folder })
        assertEquals(listOf("북마크바"), repo.folders.value)
        repo.restore(removal)
        assertEquals(listOf("북마크바", "북마크바/개발"), repo.all.value.map { it.folder })
    }

    @Test fun pinnedBookmarksKeepTheOrderTheyWerePinnedIn() = runBlocking {
        repo.import(listOf(a, b))
        val (first, second) = repo.all.value
        repo.setPinned(second.id, true)
        Thread.sleep(5)
        repo.setPinned(first.id, true)
        assertEquals(listOf("B", "A"), repo.all.value.filter { it.pinned }.sortedBy { it.pinnedAt }.map { it.title })
        repo.setPinned(second.id, false)
        assertEquals(listOf("A"), repo.all.value.filter { it.pinned }.map { it.title })
    }

    @Test fun editingABookmarkChangesItsTitleFolderAndPin() = runBlocking {
        repo.import(listOf(a))
        val saved = repo.all.value.single()
        repo.update(saved.id, " 새 이름 ", "새 폴더", pinned = true)
        val edited = repo.all.value.single()
        assertEquals(Triple("새 이름", "새 폴더", true), Triple(edited.title, edited.folder, edited.pinned))
        repo.update(saved.id, "", "", pinned = false)
        assertEquals("새 이름" to "", repo.all.value.single().let { it.title to it.folder })
    }

    // Bookmarks saved by 0.9 keep their folders, which become folders of their own, and start unpinned.
    @Test fun aVersionOneDatabaseIsUpgraded() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "upgrade-test.db"
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
            old.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL UNIQUE, folder TEXT NOT NULL, created_at INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE logins (id INTEGER PRIMARY KEY AUTOINCREMENT, origin TEXT NOT NULL, username TEXT NOT NULL, password_enc TEXT NOT NULL, UNIQUE (origin, username))")
            old.execSQL("INSERT INTO bookmarks (title, url, folder, created_at) VALUES ('B', 'https://b.com/', '북마크바/개발', 1)")
            old.execSQL("INSERT INTO logins (origin, username, password_enc) VALUES ('https://b.com', 'me', 'x')")
            old.version = 1
        }
        val upgraded = AppDatabase(context, name)
        try {
            val repo = BookmarkRepository(upgraded)
            assertEquals(listOf("북마크바", "북마크바/개발"), repo.folders.value)
            assertFalse(repo.all.value.single().pinned)
            upgraded.readableDatabase.rawQuery("SELECT COUNT(*) FROM logins", null).use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun deleteByUrlRemovesOnlyThatUrl() = runBlocking {
        repo.import(listOf(a, b))
        repo.deleteByUrl("https://a.com/")
        assertEquals(listOf("https://b.com/"), repo.all.value.map { it.url })
    }
}
