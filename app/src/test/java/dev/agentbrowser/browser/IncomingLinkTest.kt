package dev.agentbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingLinkTest {
    private val view = "android.intent.action.VIEW"
    private val send = "android.intent.action.SEND"

    @Test fun anOpenedLinkIsTaken() = assertEquals("https://ex.com/a?b=1", incomingLink(view, "https://ex.com/a?b=1", null))
    @Test fun anOpenedLinkMayBeInCapitals() = assertEquals("HTTPS://ex.com/", incomingLink(view, "HTTPS://ex.com/", null))
    @Test fun aLinkForAnAppIsNotTaken() = assertNull(incomingLink(view, "myapp://callback", null))
    @Test fun aFileIsNotTaken() = assertNull(incomingLink(view, "file:///sdcard/a.html", null))
    @Test fun aSharedLinkIsTaken() = assertEquals("https://x.com/a/status/1", incomingLink(send, null, "https://x.com/a/status/1"))
    @Test fun aLinkSharedAfterATitleIsFound() =
        assertEquals("https://ex.com/post", incomingLink(send, null, "A good read\nhttps://ex.com/post"))
    @Test fun punctuationAfterASharedLinkIsLeftOut() =
        assertEquals("https://ex.com/post", incomingLink(send, null, "See (https://ex.com/post)."))
    @Test fun sharedTextWithoutALinkIsNotTaken() = assertNull(incomingLink(send, null, "just some words"))
    @Test fun otherActionsAreNotTaken() = assertNull(incomingLink("android.intent.action.MAIN", "https://ex.com/", null))
}
