package dev.agentbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class SiteIconsTest {
    @Test fun aTouchIconComesFirstThenTheLargestIconThenTheSitesDefault() = assertEquals(
        listOf(
            "https://a.com/apple.png",
            "https://a.com/big.png",
            "https://cdn.a.com/small.png",
            "https://a.com/favicon.ico",
        ),
        iconCandidates(
            """
            <html><head>
              <link rel="icon" href="//cdn.a.com/small.png" sizes="16x16">
              <link rel="shortcut icon" href="/big.png" sizes="96x96">
              <link rel="icon" href="/logo.svg" type="image/svg+xml">
              <link rel="apple-touch-icon" href="apple.png">
            </head></html>
            """.trimIndent(),
            "https://a.com/",
        ),
    )

    @Test fun aPageWithoutIconsFallsBackToTheSitesDefault() =
        assertEquals(listOf("https://a.com/favicon.ico"), iconCandidates("<html></html>", "https://a.com/path/page"))

    @Test fun anIconAddressIsResolvedAgainstThePage() =
        assertEquals("https://a.com/path/i.png", iconCandidates("""<link rel="icon" href="i.png">""", "https://a.com/path/page").first())

    @Test fun dataAndScriptAddressesAreSkipped() = assertEquals(
        listOf("https://a.com/favicon.ico"),
        iconCandidates("""<link rel="icon" href="data:image/png;base64,AAA"><link rel="icon" href="javascript:x">""", "https://a.com/"),
    )

    @Test fun eachSiteHasItsOwnFileName() {
        assertEquals("www.naver.com.png", iconFileName("https://www.naver.com/news?x=1"))
        assertEquals("a.com_8080.png", iconFileName("http://a.com:8080/"))
    }
}
