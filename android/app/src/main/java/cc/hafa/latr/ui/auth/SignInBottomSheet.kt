package cc.hafa.latr.ui.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.LatrTheme
import cc.hafa.latr.util.InfoPages

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInBottomSheet(
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    var showPrivacy by remember { mutableStateOf(false) }
    var showSupport by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 32.dp, bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Sync your todos",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Sign in to sync across devices",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = {
                    onSignIn()
                    onDismiss()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text("Sign in with Google")
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = { showPrivacy = true }) {
                Text("Privacy")
            }
            TextButton(onClick = { showSupport = true }) {
                Text("Support")
            }
            TextButton(onClick = { uriHandler.openUri(InfoPages.FEEDBACK_URL) }) {
                Text("Feedback")
            }
            TextButton(onClick = { uriHandler.openUri(InfoPages.SOURCE_URL) }) {
                Text("Source code")
            }
        }
    }

    if (showPrivacy) {
        InfoBottomSheet(InfoPages.PRIVACY_ASSET, InfoPages.PRIVACY_PATH, onDismiss = { showPrivacy = false })
    }

    if (showSupport) {
        InfoBottomSheet(InfoPages.SUPPORT_ASSET, InfoPages.SUPPORT_PATH, onDismiss = { showSupport = false })
    }
}

@Preview
@Composable
private fun SignInBottomSheetPreview() {
    LatrTheme {
        SignInBottomSheet(
            onSignIn = {},
            onDismiss = {}
        )
    }
}
