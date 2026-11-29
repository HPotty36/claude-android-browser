package dev.agentbrowser.browser

import dev.agentbrowser.ui.En
import dev.agentbrowser.ui.Ko
import java.util.Base64
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorPagesTest {
    private fun html(page: String): String {
        assertTrue(page.startsWith("data:text/html;charset=utf-8;base64,"))
        return String(Base64.getDecoder().decode(page.substringAfter("base64,")), Charsets.UTF_8)
    }

    @Test fun theWarningNamesTheSiteAndOffersBothWays() {
        val page = html(httpsOnlyPage("http.badssl.com", Ko))
        assertTrue(page.contains("http.badssl.com"))
        assertTrue(page.contains(Ko.httpsOnlyContinue))
        assertTrue(page.contains(Ko.httpsOnlyBack))
        // Only the engine's own call lets the site through, and only for this visit.
        assertTrue(page.contains("document.reloadWithHttpsOnlyException()"))
    }

    @Test fun aHostIsNeverMarkup() {
        val page = html(httpsOnlyPage("<script>x</script>", En))
        assertFalse(page.contains("<script>x"))
        assertTrue(page.contains("&lt;script&gt;x"))
    }
}
