package cc.hafa.latr.ui

// The list's pieces and headings, ported from inbox's android ui/ThreadList.kt (Piece,
// Dimmable, SectionHeader, DoneAllButton).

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper

// How far the rest of the list fades while a bundle is open, and how fast.
private const val DIMMED_ALPHA = 0.45f

/** How long the list takes to fade behind an opening bundle, and a held header's shadow to grow. */
internal const val DIM_MS = 200

/** Whether a piece of the list is faded behind an open bundle, and how a tap on it closes the bundle. */
@Immutable
internal data class Dim(
    /** whether it is faded */
    val dimmed: Boolean,
    /** close the open bundle */
    val close: () -> Unit,
)

/**
 * One piece of the list, the full width of the screen on the page's color. While a bundle is open
 * the piece fades, and a tap on it closes the bundle instead of acting; a [raised] piece is part of
 * the open bundle, on a color of its own.
 */
@Composable
internal fun Piece(dim: Dim, raised: Boolean = false, content: @Composable () -> Unit) {
    val dimmed = dim.dimmed && !raised
    val alpha by animateFloatAsState(if (dimmed) DIMMED_ALPHA else 1f, tween(DIM_MS), label = "dim")
    Box(Modifier.graphicsLayer { this.alpha = alpha }.fillMaxWidth().background(if (raised) paper.container else paper.page)) {
        Dimmable(dimmed, dim.close, content)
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
