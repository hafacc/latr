package cc.hafa.latr.util

import org.json.JSONObject

/** One headed section of an info page. */
data class InfoSection(val heading: String, val body: String)

/** An info page's text, read from `content/` (shared with web). */
data class InfoPage(val title: String, val sections: List<InfoSection>, val closing: String)

/** A run of page text, linked when [href] is set: a site path, or a full address such as `mailto:` or `https:`. */
data class TextPart(val text: String, val href: String? = null)

/** Info pages bundled from the repo's `content/`, and where their web copies live. */
object InfoPages {
    /** The web app's address, which info page links are relative to. */
    const val SITE_URL = "https://latr.hafa.cc/"

    /** Web address of the project's issue tracker, where feedback goes. */
    const val FEEDBACK_URL = "https://github.com/hafacc/latr/issues"

    /** Web address of the project's source code. */
    const val SOURCE_URL = "https://github.com/hafacc/latr"

    /** Asset holding the privacy page. */
    const val PRIVACY_ASSET = "privacy.json"

    /** Site path of the privacy page. */
    const val PRIVACY_PATH = "privacy/"

    /** Asset holding the support page. */
    const val SUPPORT_ASSET = "support.json"

    /** Site path of the support page. */
    const val SUPPORT_PATH = "support/"

    private val link = Regex("""\[([^\]]+)]\(([^)]+)\)""")
    private val scheme = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")

    /** Resolve a link's [href] against [SITE_URL], leaving full addresses as they are. */
    fun linkUrl(href: String): String =
        if (scheme.containsMatchIn(href)) {
            href
        } else {
            SITE_URL + href
        }

    /** Read a page from its JSON. */
    fun parse(json: String): InfoPage {
        val page = JSONObject(json)
        val sections = page.getJSONArray("sections")
        return InfoPage(
            title = page.getString("title"),
            sections = (0 until sections.length()).map { index ->
                val section = sections.getJSONObject(index)
                InfoSection(section.getString("heading"), section.getString("body"))
            },
            closing = page.getString("closing"),
        )
    }

    /** Split `[text](path)` links out of a page's text. */
    fun textParts(text: String): List<TextPart> {
        val parts = mutableListOf<TextPart>()
        var end = 0
        for (match in link.findAll(text)) {
            if (match.range.first > end) parts += TextPart(text.substring(end, match.range.first))
            parts += TextPart(match.groupValues[1], match.groupValues[2])
            end = match.range.last + 1
        }
        if (end < text.length) parts += TextPart(text.substring(end))
        return parts
    }
}
