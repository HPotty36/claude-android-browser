package dev.agentbrowser.x

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XLinksTest {
    @Test fun aPostIsFoundUnderItsAuthor() = assertEquals(XPostRef("1348609186725289984"), xPostRef("https://x.com/someone/status/1348609186725289984"))
    @Test fun theOldNameStillCounts() = assertEquals(XPostRef("20"), xPostRef("https://twitter.com/jack/status/20?s=20"))
    @Test fun thePhoneAddressCounts() = assertEquals(XPostRef("20"), xPostRef("https://mobile.twitter.com/jack/status/20"))
    @Test fun aPostWithoutAnAuthorInItsAddressIsFound() = assertEquals(XPostRef("77"), xPostRef("https://x.com/i/status/77"))
    @Test fun theWebFormIsFound() = assertEquals(XPostRef("77"), xPostRef("https://x.com/i/web/status/77"))
    @Test fun anOpenVideoIsNumbered() = assertEquals(XPostRef("77", video = 2), xPostRef("https://x.com/a/status/77/video/2"))
    @Test fun anOpenPhotoIsNotAVideo() = assertEquals(XPostRef("77"), xPostRef("https://x.com/a/status/77/photo/1"))
    @Test fun aProfileIsNotAPost() = assertNull(xPostRef("https://x.com/someone"))
    @Test fun theTimelineIsNotAPost() = assertNull(xPostRef("https://x.com/home"))
    @Test fun aPostNumberMustBeANumber() = assertNull(xPostRef("https://x.com/a/status/abc"))
    @Test fun anotherSiteIsNotX() = assertNull(xPostRef("https://notx.com/a/status/77"))
    @Test fun aLookalikeHostIsNotX() = assertFalse(isXAddress("https://x.com.evil.example/a/status/77"))
    @Test fun xIsX() = assertTrue(isXAddress("https://www.x.com/home"))
    @Test fun wordsAreNotAnAddress() = assertNull(xPostRef("not a link"))
    @Test fun theAuthorIsReadFromAPostsAddress() = assertEquals("someone", xAuthorIn("https://x.com/someone/status/77"))
    @Test fun anAddressWithoutAnAuthorNamesNone() = assertNull(xAuthorIn("https://x.com/i/status/77"))
    @Test fun aProfileNamesNoAuthorOfAPost() = assertNull(xAuthorIn("https://x.com/someone"))
}
