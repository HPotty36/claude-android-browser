package dev.agentbrowser.site

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PermissionDelegate

/** Which of a page's requests the user is asked about, and which are answered without asking. */
class SitePermissionsTest {
    @Test fun whereTheUserIsIsAskedAbout() =
        assertEquals(ContentAnswer.Ask(SiteAccess.LOCATION), contentAnswer(PermissionDelegate.PERMISSION_GEOLOCATION))

    @Test fun cookiesInsideAnotherSiteAreAskedAbout() =
        assertEquals(ContentAnswer.Ask(SiteAccess.STORAGE), contentAnswer(PermissionDelegate.PERMISSION_STORAGE_ACCESS))

    @Test fun reachingDevicesOnTheLocalNetworkIsAskedAbout() {
        assertEquals(ContentAnswer.Ask(SiteAccess.LOCAL_NETWORK), contentAnswer(PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS))
        assertEquals(ContentAnswer.Ask(SiteAccess.LOCAL_NETWORK), contentAnswer(PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS))
    }

    // A muted video that plays by itself disturbs no one; one with sound waits for a tap, as in other browsers.
    @Test fun silentVideosPlayBySelfButOnesWithSoundWait() {
        assertEquals(ContentAnswer.Allow, contentAnswer(PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE))
        assertEquals(ContentAnswer.Deny, contentAnswer(PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE))
    }

    @Test fun protectedVideoPlays() =
        assertEquals(ContentAnswer.Allow, contentAnswer(PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS))

    // Notifications would need a service that keeps them coming; the app has none, so pages are told no.
    @Test fun whatTheAppCannotGiveIsRefusedWithoutAsking() {
        assertEquals(ContentAnswer.Deny, contentAnswer(PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION))
        assertEquals(ContentAnswer.Deny, contentAnswer(PermissionDelegate.PERMISSION_PERSISTENT_STORAGE))
        assertEquals(ContentAnswer.Deny, contentAnswer(PermissionDelegate.PERMISSION_XR))
        assertEquals(ContentAnswer.Deny, contentAnswer(-1))
    }

    // The engine lists first the one the page wants, and the front one for a page that does not say.
    @Test fun theCameraThePageWantsIsOfferedFirst() {
        val back = MediaDevice("0", "Facing back, Orientation 90")
        val front = MediaDevice("1", "Facing front, Orientation 270")
        assertEquals(back, preferredCamera(listOf(back, front)))
        assertEquals(front, preferredCamera(listOf(front, back)))
        assertEquals(null, preferredCamera(emptyList()))
    }

    @Test fun camerasAreNamedForWhichWayTheyFace() {
        assertEquals(CameraFacing.FRONT, facingOf("camera 1, Facing front, Orientation 270"))
        assertEquals(CameraFacing.BACK, facingOf("Facing back"))
        assertEquals(CameraFacing.OTHER, facingOf("USB camera"))
    }

    @Test fun aSiteIsNamedByItsHost() {
        assertEquals("aice.study", siteOf("https://aice.study/exam/check?x=1"))
        assertEquals("not a url", siteOf("not a url"))
    }

    // Asked for the camera and the microphone, Android may let the app have one without the other; the page
    // is told what it can have rather than being refused outright.
    @Test fun androidSayingYesToAnyOfWhatWasAskedIsEnough() {
        assertEquals(true, androidGranted(mapOf("CAMERA" to true, "RECORD_AUDIO" to false)))
        assertEquals(false, androidGranted(mapOf("CAMERA" to false)))
        assertEquals(false, androidGranted(emptyMap()))
    }

    @Test fun anOriginIsTheSchemeTheHostAndAPortThatIsNotTheDefault() {
        assertEquals("https://aice.study", originOf("https://aice.study/exam/check?x=1"))
        assertEquals("http://127.0.0.1:5555", originOf("http://127.0.0.1:5555/ask"))
        assertEquals("https://a.example:8443", originOf("https://a.example:8443/"))
        assertEquals("not a url", originOf("not a url"))
    }

    // A phone can expose several back cameras (wide, macro, depth) the user cannot tell apart; the choice is
    // the front one or the back one, plus any whose way of facing is unknown.
    @Test fun theCamerasOfferedAreOneFacingEachWay() {
        val back0 = MediaDevice("0", "camera 0, Facing back, Orientation 90")
        val front1 = MediaDevice("1", "camera 1, Facing front, Orientation 270")
        val back2 = MediaDevice("2", "camera 2, Facing back, Orientation 90")
        val front3 = MediaDevice("3", "camera 3, Facing front, Orientation 270")
        val usb = MediaDevice("9", "USB camera")
        assertEquals(listOf(front1, back0), cameraChoices(listOf(back0, front1, back2, front3)))
        assertEquals(listOf(front1, back0, usb), cameraChoices(listOf(back0, usb, front1, back2)))
        assertEquals(listOf(back0), cameraChoices(listOf(back0, back2)))
        assertEquals(emptyList<MediaDevice>(), cameraChoices(emptyList()))
    }

    // The engine writes a private tab's origin with its own notes after a ^; an address can also hold characters
    // a strict parser refuses. Neither may end up in a question to the user.
    @Test fun aSiteIsNamedByItsHostWhateverElseTheAddressHolds() {
        assertEquals("map.naver.com", siteOf("https://map.naver.com^privateBrowsingId=1"))
        assertEquals("ads.example", siteOf("https://ads.example^partitionKey=%28https%2Cnews.example%29"))
        assertEquals("my_site.example.com", siteOf("https://my_site.example.com/x?q={1}|2"))
        assertEquals("https://map.naver.com", originOf("https://map.naver.com^privateBrowsingId=1"))
        assertEquals("https://a.example:8443", originOf("https://user:pw@a.example:8443/x"))
    }

    @Test fun aPageAskingForTheLocationIsNamedAlone() =
        assertEquals(
            Asker(key = "https://map.naver.com", site = "map.naver.com"),
            askerOf(SiteAccess.LOCATION, "https://map.naver.com/v5?x=1", "https://map.naver.com^privateBrowsingId=1", "https://map.naver.com/v5?x=1"),
        )

    // The answer counts for the page, so the page is named; the part of it that asked is said too.
    @Test fun aPartOfAPageAskingForTheLocationIsSaidToBeAPart() =
        assertEquals(
            Asker(key = "https://news.example", site = "news.example", part = "ads.example"),
            askerOf(SiteAccess.LOCATION, "https://news.example/a", "https://ads.example^privateBrowsingId=1", "https://news.example/a"),
        )

    // For cookies the engine names the site inside the page, and the answer is for that site inside that page only.
    @Test fun cookiesAreAskedForByTheSiteInsideThePage() {
        val inNews = askerOf(SiteAccess.STORAGE, "https://ads.example/f", "https://ads.example^partitionKey=x", "https://news.example/a")
        val inShop = askerOf(SiteAccess.STORAGE, "https://ads.example/f", "https://ads.example^partitionKey=y", "https://shop.example/")
        assertEquals("ads.example", inNews.site)
        assertEquals("news.example", inNews.inside)
        assertEquals(null, inNews.part)
        assertEquals(false, inNews.key == inShop.key)
    }

    @Test fun whatIsAllowedStaysAllowedWhileTheTabIsOpen() {
        val answers = TabAnswers()
        assertEquals(TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.CAMERA)))
        answers.allow("a", setOf(SiteAccess.CAMERA))
        assertEquals(TabAnswers.Said.Allowed, answers.about("a", setOf(SiteAccess.CAMERA)))
        assertEquals("the microphone was not asked about", TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.CAMERA, SiteAccess.MICROPHONE)))
        assertEquals("another site", TabAnswers.Said.Nothing, answers.about("b", setOf(SiteAccess.CAMERA)))
        answers.userMovedOn()
        assertEquals(TabAnswers.Said.Allowed, answers.about("a", setOf(SiteAccess.CAMERA)))
    }

    // A page that asks again and again after Block would keep a question on the screen for good.
    @Test fun whatIsBlockedIsNotAskedAgainUntilTheUserReloadsOrGoesElsewhere() {
        val answers = TabAnswers()
        answers.block("a", setOf(SiteAccess.CAMERA))
        assertEquals(TabAnswers.Said.Blocked, answers.about("a", setOf(SiteAccess.CAMERA)))
        assertEquals("asking for more does not get round it", TabAnswers.Said.Blocked, answers.about("a", setOf(SiteAccess.CAMERA, SiteAccess.MICROPHONE)))
        assertEquals(TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.LOCATION)))
        answers.userMovedOn()
        assertEquals(TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.CAMERA)))
    }

    @Test fun defaultPortsAreStrippedFromOrigins() {
        assertEquals("https://a.example", originOf("https://a.example:443/path"))
        assertEquals("http://a.example", originOf("http://a.example:80/path"))
        assertEquals("https://a.example:80", originOf("https://a.example:80/path"))
        assertEquals("http://a.example:443", originOf("http://a.example:443/path"))
    }

    @Test fun blockingRevokesPreviousAllowAndClearForgetsEverything() {
        val answers = TabAnswers()
        answers.allow("a", setOf(SiteAccess.CAMERA))
        answers.block("a", setOf(SiteAccess.CAMERA))
        assertEquals(TabAnswers.Said.Blocked, answers.about("a", setOf(SiteAccess.CAMERA)))
        answers.userMovedOn()
        assertEquals(TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.CAMERA)))

        answers.allow("a", setOf(SiteAccess.LOCATION))
        answers.clear()
        assertEquals(TabAnswers.Said.Nothing, answers.about("a", setOf(SiteAccess.LOCATION)))
    }
}
