package dev.agentbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingParametersTest {
    @Test fun tagsAreTakenOutAndTheRestKept() =
        assertEquals("https://a.com/p?keep=1#top", withoutTrackingParameters("https://a.com/p?utm_source=mail&keep=1&fbclid=abc#top"))

    @Test fun anAddressWithOnlyTagsLosesItsQuestionMark() =
        assertEquals("https://a.com/p", withoutTrackingParameters("https://a.com/p?utm_source=x&gclid=y"))

    @Test fun anAddressWithoutTagsIsLeftAsItIs() {
        val url = "https://a.com/p?q=utm_source&b=%20&&c"
        assertEquals(url, withoutTrackingParameters(url))
    }

    @Test fun namesMatchInAnyCase() = assertEquals("https://a.com/", withoutTrackingParameters("https://a.com/?UTM_Source=x"))

    @Test fun aTagInTheFragmentIsNotAParameter() {
        val url = "https://a.com/#fbclid=abc"
        assertEquals(url, withoutTrackingParameters(url))
    }

    @Test fun onlyWebAddressesAreChanged() {
        val url = "mailto:a@b.com?utm_source=x"
        assertEquals(url, withoutTrackingParameters(url))
    }
}
