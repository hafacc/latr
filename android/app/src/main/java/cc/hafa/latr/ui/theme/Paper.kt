package cc.hafa.latr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * The colors the list, its rows and its bars are drawn in, named as inbox's theme names them and
 * taken from the phone's dynamic colors: done is primary, snooze tertiary and delete error.
 */
@Immutable
data class Paper(
    /** behind the list */
    val page: Color,
    /** an open bundle, the bottom bar and the sheets */
    val container: Color,
    /** a row being edited or lifted while it is swiped, and the tag bar */
    val raised: Color,
    /** body text */
    val text: Color,
    /** headings, dates and other secondary text */
    val textSecondary: Color,
    /** the quietest text */
    val faint: Color,
    /** the search field's edge */
    val border: Color,
    /** a stronger edge, the plain todo dot */
    val borderStrong: Color,
    /** the bottom bar's edge, and the line in a sheet */
    val separator: Color,
    /** the accent: pins, the current tab, links */
    val accent: Color,
    /** text on the accent */
    val onAccent: Color,
    /** the accent's soft tint: the current tab, a highlighted row */
    val accentSoft: Color,
    /** done's color */
    val done: Color,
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
        return Paper(
            page = colors.surface,
            container = colors.surfaceContainer,
            raised = colors.surfaceContainerHighest,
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
            snooze = colors.tertiary,
            snoozeSoft = colors.tertiaryContainer,
            onSnoozeSoft = colors.onTertiaryContainer,
            snackbar = colors.inverseSurface,
            onSnackbar = colors.inverseOnSurface,
            snackbarAccent = colors.inversePrimary,
        )
    }
