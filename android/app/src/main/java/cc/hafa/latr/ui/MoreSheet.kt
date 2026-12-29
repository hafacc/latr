package cc.hafa.latr.ui

// The More sheet, after inbox's android ui/MoreSheet.kt, holding latr's account items.

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.hafa.latr.data.LeavingStep
import cc.hafa.latr.ui.auth.AuthState
import cc.hafa.latr.ui.auth.InfoBottomSheet
import cc.hafa.latr.ui.auth.ProfilePhoto
import cc.hafa.latr.ui.auth.StatsBottomSheet
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.InfoPages

private val ROW_SHAPE = RoundedCornerShape(16.dp)

/** What the More sheet hands over to, once it has closed. */
private enum class MoreStep { PRIVACY, SUPPORT, STATS, DELETE }

/**
 * The account and the app's other pages, opened by the bottom bar's More tab: the "Improve snooze
 * suggestions" switch and Stats ([isAdmin]) while signed in, Privacy, Support, Feedback and Source
 * code, then the account with Sign out and Delete account, or Sign in with Google while signed out.
 * The switch flips in place; anything else picked closes the sheet, opening its own page (Privacy,
 * Support, Stats, the delete dialog) in its place. While a sign-out or deletion ([leaving]) runs,
 * the account rows say so and do nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoreSheet(
    authState: AuthState,
    leaving: LeavingStep?,
    pickLogEnabled: Boolean,
    onPickLogChange: (Boolean) -> Unit,
    isAdmin: Boolean,
    loadPickCounts: suspend () -> List<Long>?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: (keep: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = paper
    val signedIn = authState as? AuthState.SignedIn
    val uriHandler = LocalUriHandler.current
    var step by remember { mutableStateOf<MoreStep?>(null) }
    if (step == null) {
        val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        val pick: (() -> Unit) -> Unit = { action ->
            action()
            if (step == null) onDismiss()
        }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = colors.container,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                SheetHeading("More")
                if (signedIn != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .toggleable(value = pickLogEnabled, role = Role.Switch, onValueChange = onPickLogChange)
                            .padding(horizontal = 24.dp),
                    ) {
                        Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Insights, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                        }
                        Text("Improve snooze suggestions", color = colors.text, modifier = Modifier.weight(1f))
                        Switch(checked = pickLogEnabled, onCheckedChange = null)
                    }
                    if (isAdmin) SheetRow("Stats", Icons.Outlined.BarChart) { pick { step = MoreStep.STATS } }
                }
                SheetRow("Privacy", Icons.Outlined.PrivacyTip) { pick { step = MoreStep.PRIVACY } }
                SheetRow("Support", Icons.AutoMirrored.Outlined.HelpOutline) { pick { step = MoreStep.SUPPORT } }
                SheetRow("Feedback", Icons.Outlined.Feedback) { pick { uriHandler.openUri(InfoPages.FEEDBACK_URL) } }
                SheetRow("Source code", Icons.Outlined.Code) { pick { uriHandler.openUri(InfoPages.SOURCE_URL) } }
                HorizontalDivider(color = colors.separator, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                if (signedIn != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 22.dp, end = 12.dp),
                    ) {
                        ProfilePhoto(url = signedIn.photoUrl, size = 24.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                signedIn.displayName ?: signedIn.email ?: "Account",
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (signedIn.displayName != null && signedIn.email != null) {
                                Text(
                                    signedIn.email,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = { pick(onSignOut) }, enabled = leaving == null) {
                            Text(
                                if (leaving == LeavingStep.SIGNING_OUT) "Signing out…" else "Sign out",
                                color = if (leaving == null) colors.accent else colors.textSecondary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (leaving != LeavingStep.DELETING) {
                        SheetRow(
                            "Delete account",
                            Icons.Outlined.DeleteOutline,
                            tint = if (leaving == null) MaterialTheme.colorScheme.error else colors.textSecondary,
                            enabled = leaving == null,
                        ) {
                            pick { step = MoreStep.DELETE }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 22.dp, end = 12.dp),
                    ) {
                        Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(24.dp))
                        Text(
                            "Sign in to sync your todos across devices",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { pick(onSignIn) }, enabled = leaving == null) {
                            Text("Sign in", color = if (leaving == null) colors.accent else colors.textSecondary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                // Firebase can end the sign-in before the deletion answers, so this shows signed out too.
                if (leaving == LeavingStep.DELETING) {
                    SheetRow("Deleting account…", Icons.Outlined.DeleteOutline, tint = colors.textSecondary, enabled = false) {}
                }
            }
        }
    }
    when (step) {
        MoreStep.PRIVACY -> InfoBottomSheet(InfoPages.PRIVACY_ASSET, InfoPages.PRIVACY_PATH, onDismiss = onDismiss)
        MoreStep.SUPPORT -> InfoBottomSheet(InfoPages.SUPPORT_ASSET, InfoPages.SUPPORT_PATH, onDismiss = onDismiss)
        MoreStep.STATS -> StatsBottomSheet(loadCounts = loadPickCounts, onDismiss = onDismiss)
        MoreStep.DELETE -> DeleteAccountDialog(
            onConfirm = { keep ->
                onDeleteAccount(keep)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        null -> Unit
    }
}

/** Asks whether to delete the account shared with Inbox, keeping the todos on this device or not. */
@Composable
private fun DeleteAccountDialog(onConfirm: (keep: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete your account?") },
        text = {
            Text(
                "Latr and Inbox (inbox.hafa.cc) share one account. Deleting it deletes " +
                    "everything either app synced to it: your todos and snooze times, and " +
                    "Inbox's settings, snoozes, scheduled sends and @hafa.cc address. " +
                    "Your mail stays in Gmail.",
            )
        },
        confirmButton = {
            // Three buttons don't fit the dialog's row.
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = { onConfirm(true) }) { Text("Keep todos on this device") }
                TextButton(
                    onClick = { onConfirm(false) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete everything")
                }
            }
        },
    )
}

/** A group's small heading in the sheet. */
@Composable
private fun SheetHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = paper.textSecondary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
    )
}

/** A row of the sheet: [icon] and [title], in [tint] when given; it can be pressed when [enabled]. */
@Composable
private fun SheetRow(title: String, icon: ImageVector, tint: Color? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = paper
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .heightIn(min = 52.dp)
            .clip(ROW_SHAPE)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint ?: colors.textSecondary, modifier = Modifier.size(20.dp))
        }
        Text(title, color = tint ?: colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}
