package cc.hafa.latr.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineStyleTextTest {
    private val base = Color.Black
    private val tag = Color.Blue

    private fun styles(text: String, tagsOnly: Boolean = false) =
        styledTodoText(text, base, tag, tagsOnly).spanStyles.map { Triple(it.item, it.start, it.end) }

    @Test
    fun `plain text carries no styles`() {
        assertTrue(styles("buy milk").isEmpty())
    }

    @Test
    fun `bold covers the span and dims both markers`() {
        val marker = SpanStyle(color = base.copy(alpha = 0.45f))
        assertEquals(
            listOf(
                Triple(SpanStyle(fontWeight = FontWeight.Bold), 4, 10),
                Triple(marker, 4, 5),
                Triple(marker, 9, 10),
            ),
            styles("buy *milk* now"),
        )
    }

    @Test
    fun `the first line is semibold and its markers keep the normal weight`() {
        val marker = SpanStyle(color = base.copy(alpha = 0.45f), fontWeight = FontWeight.Normal)
        assertEquals(
            listOf(
                Triple(SpanStyle(fontWeight = FontWeight.SemiBold), 0, 7),
                Triple(SpanStyle(fontWeight = FontWeight.Bold), 0, 3),
                Triple(marker, 0, 1),
                Triple(marker, 2, 3),
            ),
            styledTodoText("*a* buy\nmore", base, tag, firstLine = true).spanStyles.map { Triple(it.item, it.start, it.end) },
        )
    }

    @Test
    fun `italic uses the italic font style`() {
        assertEquals(SpanStyle(fontStyle = FontStyle.Italic), styles("_later_").first().first)
    }

    @Test
    fun `tags take the tag color`() {
        assertEquals(listOf(Triple(SpanStyle(color = tag), 4, 9)), styles("buy #milk now"))
    }

    @Test
    fun `tags only leaves bold and italic plain`() {
        assertEquals(listOf(Triple(SpanStyle(color = tag), 4, 9)), styles("*a* #milk", tagsOnly = true))
    }

    @Test
    fun `the editor transformation keeps text and offsets unchanged`() {
        val transformed = InlineStyleTransformation(base, tag)
            .filter(androidx.compose.ui.text.AnnotatedString("a *b* c"))
        assertEquals("a *b* c", transformed.text.text)
        assertEquals(3, transformed.offsetMapping.originalToTransformed(3))
    }

    @Test
    fun `links are plain without a link color`() {
        assertTrue(styles("see example.com").isEmpty())
    }

    @Test
    fun `links are underlined and lead where they point`() {
        val link = Color.Red
        val text = styledTodoText("see *example.com/a_b_c* #x", base, tag, linkColor = link)
        assertEquals(
            listOf(SpanStyle(color = link, textDecoration = TextDecoration.Underline) to (5 to 22)),
            text.spanStyles.filter { it.item.color == link }.map { it.item to (it.start to it.end) },
        )
        assertEquals(listOf("https://example.com/a_b_c"), text.getStringAnnotations("link", 0, text.length).map { it.item })
    }

    @Test
    fun `nothing inside a link styles it`() {
        val inside = styles("https://example.com/*a*_b_")
        assertTrue(inside.isEmpty())
    }
}
