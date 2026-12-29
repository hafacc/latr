package cc.hafa.latr.ui

// The search field at the bottom of the screen, after inbox's android ui/SearchBar.kt (without its
// operators, completions and recent searches: latr searches as you type).

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper

private val FIELD_SHAPE = RoundedCornerShape(22.dp)

/**
 * The search field, at the bottom of the screen in the bar's place, directly above the keyboard,
 * with a close button beside it. It takes focus as it opens; [onQuery] gets the text as it is
 * typed, its `#tags` drawn as chips; [onClose] closes search.
 */
@Composable
internal fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = paper
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val textColor = colors.text
    val tagColor = colors.accent
    val tagStyle = remember(textColor, tagColor) { InlineStyleTransformation(textColor, tagColor, tagsOnly = true) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val _ = runCatching { focus.requestFocus() }
    }
    val edge = colors.border
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.page)
            .drawBehind { drawLine(edge, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close search", tint = colors.text)
            }
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(FIELD_SHAPE)
                    .background(colors.container)
                    .border(1.dp, if (focused) colors.accent else colors.border, FIELD_SHAPE)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        val _ = runCatching { focus.requestFocus() }
                    }
                    .padding(horizontal = 12.dp),
            ) {
                if (query.isEmpty()) {
                    Text("Search todos", color = colors.textSecondary, style = MaterialTheme.typography.bodyLarge)
                }
                @Suppress("DEPRECATION") // The state-based field has no VisualTransformation.
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
                    visualTransformation = tagStyle,
                    onTextLayout = { layout = it },
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tagChips(query, { layout }, tagColor)
                        .focusRequester(focus)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = "Search todos" },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = colors.textSecondary)
                }
            }
        }
    }
}
