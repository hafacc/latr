package cc.hafa.latr.util

import org.junit.Assert.assertEquals
import org.junit.Test

class InfoPagesTest {
    @Test
    fun `splits links out of the text`() {
        assertEquals(
            listOf(TextPart("Use the "), TextPart("page", "a/"), TextPart(", then go.")),
            InfoPages.textParts("Use the [page](a/), then go."),
        )
    }

    @Test
    fun `keeps text without links whole`() {
        assertEquals(listOf(TextPart("plain")), InfoPages.textParts("plain"))
    }

    @Test
    fun `the privacy page links to account deletion`() {
        val json = requireNotNull(javaClass.classLoader?.getResourceAsStream(InfoPages.PRIVACY_ASSET))
            .bufferedReader().use { it.readText() }
        val page = InfoPages.parse(json)
        assertEquals("Privacy", page.title)
        assertEquals(
            listOf(TextPart("delete account page", "delete-account/")),
            page.sections.flatMap { InfoPages.textParts(it.body) }.filter { it.href != null },
        )
    }

    @Test
    fun `the support page links to email, a new issue and the code`() {
        val json = requireNotNull(javaClass.classLoader?.getResourceAsStream(InfoPages.SUPPORT_ASSET))
            .bufferedReader().use { it.readText() }
        val page = InfoPages.parse(json)
        assertEquals("Support", page.title)
        assertEquals(
            listOf(
                TextPart("support@inbox.hafa.cc", "mailto:support@inbox.hafa.cc"),
                TextPart("Open an issue on GitHub", "https://github.com/hafacc/latr/issues/new"),
                TextPart("on GitHub", "https://github.com/hafacc/latr"),
            ),
            page.sections.flatMap { InfoPages.textParts(it.body) }.filter { it.href != null },
        )
    }

    @Test
    fun `links resolve against the site unless they are full addresses`() {
        assertEquals("https://latr.hafa.cc/privacy/", InfoPages.linkUrl("privacy/"))
        assertEquals("mailto:a@b.c", InfoPages.linkUrl("mailto:a@b.c"))
        assertEquals("https://x.y/z", InfoPages.linkUrl("https://x.y/z"))
    }
}
