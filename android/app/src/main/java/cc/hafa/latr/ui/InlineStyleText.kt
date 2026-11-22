package cc.hafa.latr.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import cc.hafa.latr.util.InlineStyle
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.findWebLinks
import cc.hafa.latr.util.maskWebLinks

private const val MARKER_ALPHA = 0.45f
/** Opacity of the tint behind a `#tag`. */
internal const val TAG_CHIP_ALPHA = 0.12f
private const val LINK_ANNOTATION = "link"

/**
 * [text] with its `*bold*` / `_italic_` spans styled, their markers dimmed relative to [baseColor],
 * and its `#tags` in [tagColor] (their chips are drawn by [tagChips]); [tagsOnly] leaves out the spans.
 * With [firstLine], its first line is semibold, as inbox shows a todo (markers keep the normal weight).
 * Web addresses count as letters to the style and tag rules; with a [linkColor] they are underlined
 * in it and carry where they lead (for [webLinkAt]), else they are plain text, as in the editor.
 */
fun styledTodoText(
    text: String,
    baseColor: Color,
    tagColor: Color,
    tagsOnly: Boolean = false,
    linkColor: Color? = null,
    firstLine: Boolean = false,
): AnnotatedString {
    val links = findWebLinks(text)
    val masked = maskWebLinks(text, links)
    val spans = if (tagsOnly) emptyList() else InlineStyle.parse(masked)
    val tags = Tags.parse(masked)
    val linkStyle = linkColor?.let { SpanStyle(color = it, textDecoration = TextDecoration.Underline) }
    val shownLinks = if (linkStyle == null) emptyList() else links
    val firstLineEnd = if (firstLine) text.indexOf('\n').takeIf { it >= 0 } ?: text.length else 0
    if (spans.isEmpty() && tags.isEmpty() && shownLinks.isEmpty() && firstLineEnd == 0) return AnnotatedString(text)
    val dimmed = baseColor.copy(alpha = baseColor.alpha * MARKER_ALPHA)
    val marker = if (firstLine) SpanStyle(color = dimmed, fontWeight = FontWeight.Normal) else SpanStyle(color = dimmed)
    return buildAnnotatedString {
        append(text)
        if (firstLineEnd > 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), 0, firstLineEnd)
        for (tag in tags) addStyle(SpanStyle(color = tagColor), tag.start, tag.end)
        for (link in shownLinks) {
            if (linkStyle != null) addStyle(linkStyle, link.start, link.end)
            addStringAnnotation(LINK_ANNOTATION, link.href, link.start, link.end)
        }
        for (span in spans) {
            val style = when (span.style) {
                InlineStyle.Style.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                InlineStyle.Style.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            }
            addStyle(style, span.start, span.end)
            addStyle(marker, span.start, span.start + 1)
            addStyle(marker, span.end - 1, span.end)
        }
    }
}

/** The editor's twin of [styledTodoText]; markers stay in the text, so offsets map one to one. */
@Suppress("DEPRECATION") // The value-based text field styles its text with it.
class InlineStyleTransformation(
    private val baseColor: Color,
    private val tagColor: Color,
    private val tagsOnly: Boolean = false,
    private val firstLine: Boolean = false,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(styledTodoText(text.text, baseColor, tagColor, tagsOnly, firstLine = firstLine), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean =
        other is InlineStyleTransformation && other.baseColor == baseColor &&
            other.tagColor == tagColor && other.tagsOnly == tagsOnly && other.firstLine == firstLine

    override fun hashCode(): Int = ((31 * baseColor.hashCode() + tagColor.hashCode()) * 31 + tagsOnly.hashCode()) * 31 + firstLine.hashCode()
}

/**
 * Draw a rounded chip in a soft [tagColor] behind each `#tag` of [text], as laid out by [layout].
 *
 * Nothing is drawn while the text is wider than the element (a scrolled single-line field), since
 * the chips would not follow the scroll.
 */
fun Modifier.tagChips(text: String, layout: () -> TextLayoutResult?, tagColor: Color): Modifier = drawBehind {
    val result = layout() ?: return@drawBehind
    if (result.layoutInput.text.text != text || result.size.width > size.width) return@drawBehind
    val pad = 2.dp.toPx()
    val radius = CornerRadius(4.dp.toPx())
    val chip = tagColor.copy(alpha = tagColor.alpha * TAG_CHIP_ALPHA)
    for (tag in Tags.parse(maskWebLinks(text))) {
        var box: Rect? = null
        var boxLine = -1
        for (offset in tag.start until tag.end) {
            val line = result.getLineForOffset(offset)
            val charBox = result.getBoundingBox(offset)
            val current = box
            if (current != null && line == boxLine) {
                box = Rect(minOf(current.left, charBox.left), current.top, maxOf(current.right, charBox.right), current.bottom)
            } else {
                current?.let { drawRoundRect(chip, Offset(it.left - pad, it.top), Size(it.width + 2 * pad, it.height), radius) }
                box = charBox
                boxLine = line
            }
        }
        box?.let { drawRoundRect(chip, Offset(it.left - pad, it.top), Size(it.width + 2 * pad, it.height), radius) }
    }
}

/** Where the link under [position] (pixels in the text) leads, in text laid out from [styledTodoText]; null off one. */
fun webLinkAt(layout: TextLayoutResult, position: Offset): String? {
    val laidOut = layout.layoutInput.text
    val offset = layout.getOffsetForPosition(position)
    return listOf(offset, offset - 1).firstNotNullOfOrNull { index ->
        if (index !in laidOut.indices || !layout.getBoundingBox(index).contains(position)) {
            null
        } else {
            laidOut.getStringAnnotations(LINK_ANNOTATION, index, index + 1).firstOrNull()?.item
        }
    }
}
