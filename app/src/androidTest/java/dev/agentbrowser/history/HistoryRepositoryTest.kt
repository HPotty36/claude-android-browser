package dev.agentbrowser.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.agentbrowser.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryRepositoryTest {
    private val db = AppDatabase(InstrumentationRegistry.getInstrumentation().targetContext, name = null)
    private val history = HistoryRepository(db, maxEntries = 3)

    @After fun close() = db.close()

    @Test fun aSecondVisitCountsAndMovesThePageUp() = runBlocking {
        history.record("https://a.example/", at = 1)
        history.record("https://b.example/", at = 2)
        history.record("https://a.example/", at = 3)
        assertEquals(listOf("https://a.example/" to 2, "https://b.example/" to 1), history.recent(10).map { it.url to it.visits })
        assertEquals(3L, history.recent(10).first().visitedAt)
    }

    @Test fun aPageIsListedUnderItsTitleOnceItHasOne() = runBlocking {
        history.record("https://a.example/", at = 1)
        history.setTitle("https://a.example/", "Apple pie")
        history.setTitle("https://never.example/", "Not visited")
        assertEquals(listOf("Apple pie"), history.recent(10).map { it.title })
    }

    @Test fun linksToVisitedPagesAreKnown() = runBlocking {
        history.record("https://a.example/", at = 1)
        assertArrayEquals(booleanArrayOf(true, false), history.visited(listOf("https://a.example/", "https://b.example/")))
    }

    @Test fun searchingLooksAtTitlesAndAddresses() = runBlocking {
        history.record("https://a.example/pie", at = 1)
        history.setTitle("https://a.example/pie", "Apple pie")
        history.record("https://apple.example/", at = 2)
        history.record("https://b.example/", at = 3)
        assertEquals(listOf("https://apple.example/", "https://a.example/pie"), history.search("apple", 10).map { it.url })
        assertEquals(listOf("https://a.example/pie"), history.search("PIE", 10).map { it.url })
    }

    @Test fun pagesCanBeForgottenOneByOneOrAllAtOnce() = runBlocking {
        history.record("https://a.example/", at = 1)
        history.record("https://b.example/", at = 2)
        history.delete("https://a.example/")
        assertEquals(listOf("https://b.example/"), history.recent(10).map { it.url })
        history.clear()
        assertEquals(emptyList<HistoryEntry>(), history.recent(10))
    }

    @Test fun onlyTheMostRecentPagesAreKept() = runBlocking {
        (1..5).forEach { history.record("https://p$it.example/", at = it.toLong()) }
        assertEquals(listOf("https://p5.example/", "https://p4.example/", "https://p3.example/"), history.recent(10).map { it.url })
    }

    // Android gives up reading a row of more than about 2 MB, and SQLite a search for more than 50,000 letters.
    @Test fun aHugeTitleOrSearchDoesNotBreakTheHistory() = runBlocking {
        history.record("https://a.example/", at = 1)
        history.setTitle("https://a.example/", "x".repeat(3_000_000))
        assertEquals("x".repeat(300), history.recent(10).single().title)
        // As 0.12.0 kept them.
        db.writableDatabase.execSQL("UPDATE history SET title = ?", arrayOf("y".repeat(3_000_000)))
        assertEquals("y".repeat(300), history.recent(10).single().title)
        assertEquals(emptyList<HistoryEntry>(), history.search("z".repeat(60_000), 10))
    }
}
