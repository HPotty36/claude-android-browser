package dev.agentbrowser.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersTest {
    @Test fun aPathHasAParentAndAName() {
        assertEquals("북마크바", parentOf("북마크바/개발"))
        assertEquals("", parentOf("북마크바"))
        assertEquals("개발", nameOf("북마크바/개발"))
        assertEquals("북마크바/개발", childPath("북마크바", "개발"))
        assertEquals("개발", childPath("", "개발"))
    }

    @Test fun everyLevelAboveAFolderIsAFolderToo() =
        assertEquals(listOf("a", "a/b", "a/b/c"), ancestorsOf("a/b/c"))

    @Test fun theTopLevelHasNoFolders() = assertEquals(emptyList<String>(), ancestorsOf(""))

    @Test fun onlyTheFoldersDirectlyInsideAreListed() = assertEquals(
        listOf("a/x", "a/y"),
        subfolders(listOf("a", "a/y", "a/x", "a/x/deep", "b", "ab"), "a"),
    )

    @Test fun theTopLevelListsItsOwnFolders() = assertEquals(listOf("a", "b"), subfolders(listOf("b", "a", "a/x"), ""))

    @Test fun aFolderHoldsWhatIsInsideItAndNothingThatOnlySharesItsName() {
        assertTrue(isWithin("a/b", "a"))
        assertTrue(isWithin("a", "a"))
        assertFalse(isWithin("ab", "a"))
        assertTrue(isWithin("anything", ""))
    }

    @Test fun movingAFolderCarriesWhatIsInsideIt() {
        assertEquals("b/x", movedPath("a/x", from = "a", to = "b"))
        assertEquals("b", movedPath("a", from = "a", to = "b"))
        assertEquals("c", movedPath("c", from = "a", to = "b"))
    }

    @Test fun aFolderNameIsTrimmedAndCannotHoldTheSeparator() {
        assertEquals("개발 자료", cleanFolderName("  개발 자료 "))
        assertEquals("a∕b", cleanFolderName("a/b"))
        assertNull(cleanFolderName("   "))
    }

    @Test fun ancestorsDropBlankSegments() {
        assertEquals(listOf("Sub"), ancestorsOf("/Sub"))
        assertEquals(listOf("a", "a/b"), ancestorsOf("a//b/"))
        assertEquals(emptyList<String>(), ancestorsOf("///"))
    }

    @Test fun cleanFolderPathDropsBlankSegmentsAndCapsLength() {
        assertEquals("a/b", cleanFolderPath(" /a / / b/ "))
        assertEquals("", cleanFolderPath(" / / "))
        assertEquals("a/b", cleanFolderPath("a/b/cccc", maxLength = 4))
    }
}
