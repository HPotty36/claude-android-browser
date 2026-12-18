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

    @Test fun theFrontCameraIsOfferedFirst() {
        val cameras = listOf(MediaDevice("0", "Facing back, Orientation 90"), MediaDevice("1", "Facing front, Orientation 270"))
        assertEquals("1", preferredCamera(cameras)?.id)
    }

    @Test fun withNoFrontCameraTheFirstIsOffered() {
        assertEquals("a", preferredCamera(listOf(MediaDevice("a", "USB camera"), MediaDevice("b", "Other")))?.id)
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
}
