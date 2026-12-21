package tachiyomi.data.release

/**
 * Returns the notes on a GitHub release's web [page], turned back from HTML into the Markdown the API gives, or null
 * when the page has none.
 */
internal fun releaseNotesFromPage(page: String): String? {
    val start = page.indexOf(NOTES_CLASS).takeIf { it >= 0 } ?: return null
    val contentStart = page.indexOf('>', start) + 1
    var depth = 1
    var position = contentStart
    while (depth > 0) {
        val opening = page.indexOf("<div", position).takeIf { it >= 0 } ?: Int.MAX_VALUE
        val closing = page.indexOf("</div>", position).takeIf { it >= 0 } ?: return null
        if (opening < closing) {
            depth++
            position = opening + 1
        } else {
            depth--
            position = closing + 1
        }
    }
    val html = page.substring(contentStart, position - 1)
    // Line breaks in the HTML only separate its tags, and the notes' own breaks are tags
    val markdown = html
        .replace("\n", "")
        .replace(headingRegex) { "\n" + "#".repeat(it.groupValues[1].toInt()) + " " }
        .replace(listItemRegex, "\n* ")
        // A mention stays as text, as the update screen links mentions itself
        .replace(linkRegex) { link ->
            val (address, text) = link.destructured
            if (text.startsWith("@")) text else "[$text]($address)"
        }
        // A list ends with a blank line, or the text after it joins its last item
        .replace(listEndRegex, "\n\n")
        .replace(lineEndRegex, "\n")
        .replace(tagRegex, "")
        .let(::unescaped)
        .lines()
        .joinToString("\n") { it.trim() }
        .replace(blankLinesRegex, "\n\n")
        .trim()
    return markdown.ifEmpty { null }
}

private fun unescaped(text: String) = text
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&amp;", "&")

private const val NOTES_CLASS = "class=\"markdown-body"
private val headingRegex = """<h([1-6])[^>]*>""".toRegex()
private val listItemRegex = """<li[^>]*>""".toRegex()
private val linkRegex = """<a [^>]*href="([^"]*)"[^>]*>(.*?)</a>""".toRegex()
private val lineEndRegex = """</(?:h[1-6]|p|div)>|<br\s*/?>""".toRegex()
private val listEndRegex = """</(?:ul|ol)>""".toRegex()
private val tagRegex = """<[^>]+>""".toRegex()
private val blankLinesRegex = """\n{3,}""".toRegex()
