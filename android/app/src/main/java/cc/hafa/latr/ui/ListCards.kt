package cc.hafa.latr.ui

// The list's section cards and headings, ported from inbox's android ui/ThreadList.kt (Piece,
// Dimmable, SectionHeader, DoneAllButton).

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper

private val CARD_RADIUS = 18.dp
private val INNER_RADIUS = 17.dp
private val RAISED_RADIUS = 20.dp

// How far the rest of the list fades while a bundle is open, and how fast.
private const val DIMMED_ALPHA = 0.45f

/** How long the list takes to fade behind an opening bundle, and the bundle to lift. */
internal const val DIM_MS = 200

// How far a raised piece's shadow may spread past its sides, more than it ever does.
private val SHADOW_SPREAD = 32.dp

/** Which part of an open bundle a raised piece draws: all of it, its header, a row between, or its footer. */
internal enum class RaisedPart {
    /** the whole bundle */
    WHOLE,

    /** its header */
    TOP,

    /** a row between */
    MIDDLE,

    /** its footer */
    BOTTOM,
}

/** Whether a piece of the list is faded behind an open bundle, and how a tap on it closes the bundle. */
@Immutable
internal data class Dim(
    /** whether it is faded */
    val dimmed: Boolean,
    /** close the open bundle */
    val close: () -> Unit,
)

private fun cardShape(first: Boolean, last: Boolean, radius: Dp): Shape = RoundedCornerShape(
    topStart = if (first) radius else 0.dp,
    topEnd = if (first) radius else 0.dp,
    bottomStart = if (last) radius else 0.dp,
    bottomEnd = if (last) radius else 0.dp,
)

/**
 * One piece of a section's card: hairline border around, a separator above all but the first. While
 * a bundle is open the piece fades, and a tap on it closes the bundle instead of acting. A
 * [raised] piece is the open bundle, lifted out of the card with a little room around it, drawn
 * whole or as the [part] its header or its body makes.
 */
@Composable
internal fun Piece(
    first: Boolean,
    last: Boolean,
    dim: Dim,
    raised: Boolean = false,
    part: RaisedPart = RaisedPart.WHOLE,
    shadow: Dp = RAISED_SHADOW,
    content: @Composable () -> Unit,
) {
    val dimmed = dim.dimmed && !raised
    val alpha by animateFloatAsState(if (dimmed) DIMMED_ALPHA else 1f, tween(DIM_MS), label = "dim")
    // The room around a raised piece grows with it rather than jumping in.
    val side by animateDpAsState(if (raised) 8.dp else 12.dp, tween(DIM_MS), label = "raisedSide")
    val gap by animateDpAsState(if (raised) 10.dp else 0.dp, tween(DIM_MS), label = "raisedGap")
    val colors = paper
    val frame = if (raised || gap > 0.dp) {
        val top = part == RaisedPart.WHOLE || part == RaisedPart.TOP
        val bottom = part == RaisedPart.WHOLE || part == RaisedPart.BOTTOM
        Modifier
            .then(if (top) Modifier else Modifier.withoutTopShadow(bottom))
            .padding(start = side, end = side, top = if (top) gap else 0.dp, bottom = if (bottom) gap else 0.dp)
            .fillMaxWidth()
            .shadow(shadow, cardShape(top, bottom, RAISED_RADIUS))
            .clip(cardShape(top, bottom, RAISED_RADIUS))
            .background(colors.border)
            .padding(start = 1.dp, end = 1.dp, top = if (top) 1.dp else 0.dp, bottom = if (bottom) 1.dp else 0.dp)
            .clip(cardShape(top, bottom, RAISED_RADIUS - 1.dp))
    } else {
        Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(cardShape(first, last, CARD_RADIUS))
            .background(colors.border)
            .padding(start = 1.dp, end = 1.dp, top = if (first) 1.dp else 0.dp, bottom = 1.dp)
            .clip(cardShape(first, last, INNER_RADIUS))
    }
    Box(modifier = Modifier.graphicsLayer { this.alpha = alpha }.then(frame).background(colors.card)) {
        Dimmable(dimmed, dim.close, content)
    }
}

/**
 * Draw without the part of the shadow that spills over the top edge, onto the piece above: each
 * piece of an open bundle casts its own shadow, and one piece's falling across the row above it
 * would show as a line between them. The sides keep theirs, and the bottom too when [bottom].
 */
private fun Modifier.withoutTopShadow(bottom: Boolean): Modifier = drawWithContent {
    val spread = SHADOW_SPREAD.toPx()
    clipRect(left = -spread, top = 0f, right = size.width + spread, bottom = if (bottom) size.height + spread else size.height) {
        this@drawWithContent.drawContent()
    }
}

/**
 * Content that, while [dimmed], is covered by a tap target that closes the open bundle. Dimmed
 * content is hidden from TalkBack, which closes the bundle through the open bundle's own header.
 */
@Composable
private fun Dimmable(dimmed: Boolean, close: () -> Unit, content: @Composable () -> Unit) {
    Box {
        Box(if (dimmed) Modifier.clearAndSetSemantics {} else Modifier) { content() }
        if (dimmed) {
            Box(
                Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .clickable(interactionSource = null, indication = null, onClick = close),
            )
        }
    }
}

/** A section's heading, "Today · 3", with [onDoneAll] as its Done all when given; faded behind an open bundle. */
@Composable
internal fun SectionHeader(title: String, onDoneAll: (() -> Unit)?, dim: Dim) {
    val alpha by animateFloatAsState(if (dim.dimmed) DIMMED_ALPHA else 1f, tween(DIM_MS), label = "dimHead")
    Box(Modifier.graphicsLayer { this.alpha = alpha }) {
        Dimmable(dim.dimmed, dim.close) { SectionTitle(title, onDoneAll) }
    }
}

@Composable
private fun SectionTitle(title: String, onDoneAll: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 20.dp, end = 8.dp, bottom = if (onDoneAll == null) 8.dp else 0.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = paper.textSecondary,
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (onDoneAll == null) 0.dp else 12.dp)
                .semantics { heading() },
        )
        if (onDoneAll != null) DoneAllButton(onDoneAll)
    }
}

/** "Done all": marks a section's or a bundle's todos done. */
@Composable
internal fun DoneAllButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Outlined.DoneAll, contentDescription = null, tint = paper.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Done all", color = paper.textSecondary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
