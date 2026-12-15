package dev.agentbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabOrderTest {
    @Test fun closingAnotherTabKeepsTheCurrentOne() = assertEquals(2L, currentAfterClose(listOf(1, 2, 3), current = 2, closing = 3))
    @Test fun closingTheCurrentTabMovesToTheOneBefore() = assertEquals(2L, currentAfterClose(listOf(1, 2, 3), current = 3, closing = 3))
    @Test fun closingTheFirstTabMovesToTheNext() = assertEquals(2L, currentAfterClose(listOf(1, 2, 3), current = 1, closing = 1))
    @Test fun closingTheOnlyTabLeavesNone() = assertNull(currentAfterClose(listOf(7), current = 7, closing = 7))
    @Test fun closingAWindowAPageOpenedGoesBackToThatPage() =
        assertEquals(1L, currentAfterClose(listOf(1, 2, 3), current = 3, closing = 3, opener = 1))
    @Test fun anOpenerThatIsGoneIsNotGoneBackTo() =
        assertEquals(2L, currentAfterClose(listOf(2, 3), current = 3, closing = 3, opener = 1))
    @Test fun closingAWindowInTheBackgroundKeepsTheCurrentTab() =
        assertEquals(2L, currentAfterClose(listOf(1, 2, 3), current = 2, closing = 3, opener = 1))
    @Test fun closingAnUnknownTabChangesNothing() = assertEquals(1L, currentAfterClose(listOf(1, 2), current = 1, closing = 9))

    @Test fun theNextTabIsTheOneAfter() = assertEquals(2L, neighbourTab(listOf(1, 2, 3), current = 1, step = 1))
    @Test fun theTabBeforeTheFirstIsTheLast() = assertEquals(3L, neighbourTab(listOf(1, 2, 3), current = 1, step = -1))
    @Test fun theTabAfterTheLastIsTheFirst() = assertEquals(1L, neighbourTab(listOf(1, 2, 3), current = 3, step = 1))
    @Test fun aLoneTabIsItsOwnNeighbour() = assertEquals(7L, neighbourTab(listOf(7), current = 7, step = 1))

    @Test fun aTabWithAnEarlierPageGoesBackToIt() = assertEquals(BackOut.Nowhere, backOutTarget(canGoBack = true, hasOpener = true, fromApp = true))
    @Test fun aSignInWindowGoesBackToItsPage() = assertEquals(BackOut.Opener, backOutTarget(canGoBack = false, hasOpener = true, fromApp = false))
    @Test fun aLinkFromAnAppGoesBackToTheApp() = assertEquals(BackOut.App, backOutTarget(canGoBack = false, hasOpener = false, fromApp = true))
    @Test fun anOrdinaryTabStaysPut() = assertEquals(BackOut.Nowhere, backOutTarget(canGoBack = false, hasOpener = false, fromApp = false))
}
