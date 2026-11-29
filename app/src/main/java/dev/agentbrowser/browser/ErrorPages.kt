package dev.agentbrowser.browser

import dev.agentbrowser.ui.Strings
import java.util.Base64

private fun escape(text: String) = text
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

/**
 * The page shown in place of a site that cannot be opened over HTTPS while HTTPS only is on. Continuing lets the
 * engine open that site unencrypted, for this visit only.
 */
fun httpsOnlyPage(host: String, s: Strings): String {
    val name = escape(host)
    val html = """
        <!doctype html>
        <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>${escape(s.httpsOnlyTitle)}</title>
        <style>
          :root { color-scheme: light dark; --accent: #0F6B5C; --on-accent: #fff; --muted: #5b6460; }
          @media (prefers-color-scheme: dark) { :root { --accent: #7FD6C2; --on-accent: #00382E; --muted: #a9b3af; } }
          body { font-family: system-ui, sans-serif; margin: 0; padding: 72px 28px; max-width: 560px; margin-inline: auto; line-height: 1.55; }
          h1 { font-size: 22px; font-weight: 600; margin: 0 0 12px; }
          p { color: var(--muted); margin: 0 0 28px; }
          .actions { display: flex; gap: 12px; flex-wrap: wrap; }
          button { font: inherit; font-weight: 600; border-radius: 999px; padding: 12px 22px; border: 1px solid var(--accent); }
          .primary { background: var(--accent); color: var(--on-accent); }
          .secondary { background: none; color: var(--accent); }
        </style></head>
        <body>
          <h1>${escape(s.httpsOnlyTitle)}</h1>
          <p>${escape(s.httpsOnlyBody).replace("%s", "<b>$name</b>")}</p>
          <div class="actions">
            <button class="primary" id="back" onclick="history.back()">${escape(s.httpsOnlyBack)}</button>
            <button class="secondary" onclick="document.reloadWithHttpsOnlyException()">${escape(s.httpsOnlyContinue)}</button>
          </div>
          <script>if (history.length < 2) document.getElementById("back").style.display = "none";</script>
        </body></html>
    """.trimIndent()
    return "data:text/html;charset=utf-8;base64," + Base64.getEncoder().encodeToString(html.toByteArray(Charsets.UTF_8))
}
