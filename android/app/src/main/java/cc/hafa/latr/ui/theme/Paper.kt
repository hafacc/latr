package cc.hafa.latr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The colors the list, its rows and its bars are drawn in, named as inbox's theme names them and
 * taken from the phone's dynamic colors: done is primary, snooze tertiary and delete error.
 */
@Immutable
data class Paper(
    /** behind the list */
    val page: Color,
    /** a section card, a row, the bottom bar and the sheets */
    val card: Color,
    /** a row lifted while it is swiped */
    val raised: Color,
    /** a row being edited */
    val hover: Color,
    /** body text */
    val text: Color,
    /** headings, dates and other secondary text */
    val textSecondary: Color,
    /** the quietest text */
    val faint: Color,
    /** a card's hairline edge */
    val border: Color,
    /** a stronger edge, the plain todo dot */
    val borderStrong: Color,
    /** the line between rows */
    val separator: Color,
    /** the accent: pins, the current tab, links */
    val accent: Color,
    /** text on the accent */
    val onAccent: Color,
    /** the accent's soft tint: the current tab, a highlighted row */
    val accentSoft: Color,
    /** done's color */
    val done: Color,
    /** done's soft tint */
    val doneSoft: Color,
    /** snooze's color */
    val snooze: Color,
    /** snooze's soft tint */
    val snoozeSoft: Color,
    /** text on snooze's soft tint */
    val onSnoozeSoft: Color,
    /** the undo bar */
    val snackbar: Color,
    /** text on the undo bar */
    val onSnackbar: Color,
    /** the undo bar's button */
    val snackbarAccent: Color,
)

/** The [Paper] of the current color scheme. */
val paper: Paper
    @Composable
    @ReadOnlyComposable
    get() {
        val colors = MaterialTheme.colorScheme
        val dark = colors.surface.luminance() < 0.5f
        val card = if (dark) colors.surfaceContainer else colors.surfaceContainerLowest
        return Paper(
            page = if (dark) colors.surfaceContainerLowest else colors.surfaceContainer,
            card = card,
            raised = if (dark) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
            hover = if (dark) colors.surfaceContainerHigh else colors.surfaceContainerLow,
            text = colors.onSurface,
            textSecondary = colors.onSurfaceVariant,
            faint = colors.onSurfaceVariant.copy(alpha = 0.75f),
            border = colors.outlineVariant,
            borderStrong = colors.outline,
            separator = colors.outlineVariant.copy(alpha = 0.6f),
            accent = colors.primary,
            onAccent = colors.onPrimary,
            accentSoft = colors.secondaryContainer,
            done = colors.primary,
            doneSoft = colors.primaryContainer,
            snooze = colors.tertiary,
            snoozeSoft = colors.tertiaryContainer,
            onSnoozeSoft = colors.onTertiaryContainer,
            snackbar = colors.inverseSurface,
            onSnackbar = colors.inverseOnSurface,
            snackbarAccent = colors.inversePrimary,
        )
    }
