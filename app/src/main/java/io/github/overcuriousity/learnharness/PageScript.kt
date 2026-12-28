package io.github.overcuriousity.learnharness

/** The call of [js] (assets/page.js) that runs in every page before the page's own scripts. */
fun buildPageScript(js: String, css: String, layoutWidth: Int, look: Boolean): String =
    """(${js.trim()})({"width":$layoutWidth,"css":${if (look) quoted(css) else "null"}});"""

private fun quoted(text: String) = buildString {
    append('"')
    for (char in text) when {
        char == '"' || char == '\\' -> append('\\').append(char)
        char == '\n' -> append("\\n")
        char == '\r' -> append("\\r")
        char == '\t' -> append("\\t")
        char == '<' || char < ' ' || char == '\u2028' || char == '\u2029' -> append("\\u%04x".format(char.code))
        else -> append(char)
    }
    append('"')
}
