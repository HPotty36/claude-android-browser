package dev.agentbrowser.passwords

import java.net.URI

/** [origin] is scheme://host[:port]. */
data class ParsedLogin(val origin: String, val username: String, val password: String)

data class CsvParseResult(val logins: List<ParsedLogin>, val skipped: Int)

/**
 * Reads the password CSV that Chrome exports. Columns are found by header name, so their order does
 * not matter. Rows that are not http(s) sites or have no password are counted in [CsvParseResult.skipped].
 * Never throws: a file without url, username and password columns yields an empty result.
 */
fun parsePasswordCsv(csv: String): CsvParseResult {
    val rows = parseCsvRows(csv.removePrefix("﻿")).filterNot { row -> row.all { it.isBlank() } }
    val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return CsvParseResult(emptyList(), 0)
    val urlAt = header.indexOf("url")
    val userAt = header.indexOf("username")
    val passwordAt = header.indexOf("password")
    if (urlAt < 0 || userAt < 0 || passwordAt < 0) return CsvParseResult(emptyList(), 0)

    val logins = mutableListOf<ParsedLogin>()
    var skipped = 0
    for (row in rows.drop(1)) {
        val origin = row.getOrNull(urlAt)?.let(::originOf)
        val password = row.getOrNull(passwordAt).orEmpty()
        if (origin == null || password.isEmpty()) {
            skipped++
            continue
        }
        logins += ParsedLogin(origin, row.getOrNull(userAt).orEmpty(), password)
    }
    return CsvParseResult(logins, skipped)
}

private val HTTP_ORIGIN = Regex("""^(https?)://(?:[^/?#]*@)?(\[[^\]]+]|[^/?#:@]+)(?::(\d+))?""", RegexOption.IGNORE_CASE)

/** scheme://host[:port] of an http(s) URL (omitting default ports 80/443), or null for anything else. */
fun originOf(url: String): String? {
    val match = HTTP_ORIGIN.find(url.trim()) ?: return null
    val scheme = match.groupValues[1].lowercase()
    val host = match.groupValues[2].lowercase()
    if (host.isEmpty()) return null
    val port = match.groupValues[3].takeIf {
        it.isNotEmpty() && !((scheme == "http" && it == "80") || (scheme == "https" && it == "443"))
    }
    return "$scheme://$host" + if (port != null) ":$port" else ""
}

/** RFC 4180: quoted fields may hold commas, line breaks and doubled quotes. */
private fun parseCsvRows(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    fun endRow() {
        row += field.toString()
        field.clear()
        rows += row
        row = mutableListOf()
    }
    while (i < text.length) {
        val c = text[i]
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            quoted && c == '"' -> quoted = false
            quoted -> field.append(c)
            c == '"' && field.isEmpty() -> quoted = true
            c == ',' -> { row += field.toString(); field.clear() }
            c == '\r' -> { if (text.getOrNull(i + 1) == '\n') i++; endRow() }
            c == '\n' -> endRow()
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}
