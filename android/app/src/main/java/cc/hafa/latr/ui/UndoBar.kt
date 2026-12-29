package cc.hafa.latr.ui

// The undo pill, ported from inbox's android ui/UndoBar.kt.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper

/** The icon for an undo bar saying [label]: what the action it takes back did. */
internal fun undoIcon(label: String): ImageVector = when {
    label.startsWith("Snoozed") -> Icons.Outlined.Schedule
    label.startsWith("Deleted") -> Icons.Outlined.Delete
    label.startsWith("Pinned") -> Icons.Outlined.PushPin
    else -> Icons.Outlined.Check
}

/** The dark pill offering to take back the last action, saying [label]. */
@Composable
internal fun UndoBar(label: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val colors = paper
    Surface(
        color = colors.snackbar,
        contentColor = colors.onSnackbar,
        shape = CircleShape,
        shadowElevation = 6.dp,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Icon(undoIcon(label), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            TextButton(onClick = onUndo) {
                Text("Undo", color = colors.snackbarAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
