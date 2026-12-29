package cc.hafa.latr.ui

// A todo's row, ported from inbox's android ui/TodoRow.kt, with latr's editor (display text at
// rest, a field while edited) and long press to pin.

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.SwipeSide
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.TodoSwipeAction
import cc.hafa.latr.util.findWebLinks
import cc.hafa.latr.util.formatListDate
import cc.hafa.latr.util.formatWakeTime
import cc.hafa.latr.util.isEnterAsText
import cc.hafa.latr.util.lapsedMarker
import cc.hafa.latr.util.todoSwipeAction
import kotlinx.coroutines.launch

// A todo's done, snoozed or pinned mark.
private val MARK_SIZE = 20.dp

// How long a todo's check takes to fill.
private const val TICK_MS = 200

/** Tags to offer while one is typed, and what picking one does. */
class TagSuggestions(
    /** the tags offered, without `#` */
    val names: List<String>,
    /** complete the tag being typed with one of [names] */
    val pick: (String) -> Unit,
)

/** How each of [todoSwipeAction]'s actions is labeled and drawn. */
private enum class TodoSwipe(val label: String, val icon: ImageVector) {
    SNOOZE("Snooze", Icons.Rounded.Schedule),
    RESTORE("Restore", Icons.AutoMirrored.Rounded.Undo),
    DONE("Done", Icons.Rounded.Check),
    DELETE("Delete", Icons.Rounded.Delete),
}

private fun todoSwipe(action: TodoSwipeAction): TodoSwipe = when (action) {
    TodoSwipeAction.SNOOZE -> TodoSwipe.SNOOZE
    TodoSwipeAction.REACTIVATE -> TodoSwipe.RESTORE
    TodoSwipeAction.DONE -> TodoSwipe.DONE
    TodoSwipeAction.DELETE -> TodoSwipe.DELETE
}

/** A swipe's look in latr's colors: snooze tertiary, done primary, delete error, restore secondary. */
@Composable
private fun todoSwipeLook(swipe: TodoSwipe): SwipeLook {
    val colors = MaterialTheme.colorScheme
    return when (swipe) {
        TodoSwipe.SNOOZE -> SwipeLook(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary, colors.onTertiary, swipe.icon, swipe.label)
        TodoSwipe.RESTORE -> SwipeLook(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary, colors.onSecondary, swipe.icon, swipe.label)
        TodoSwipe.DONE -> SwipeLook(colors.primaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary, swipe.icon, swipe.label)
        TodoSwipe.DELETE -> SwipeLook(colors.errorContainer, colors.onErrorContainer, colors.error, colors.onError, swipe.icon, swipe.label)
    }
}

/** What a todo's row can ask for. */
class TodoRowActions(
    /** the editor took focus */
    val focused: (String) -> Unit,
    /** the editor lost focus */
    val blurred: (String) -> Unit,
    /** text typed into the editor */
    val editText: (String, String) -> Unit,
    /** mark it done */
    val complete: (Todo) -> Unit,
    /** make a done or snoozed todo active */
    val restore: (Todo) -> Unit,
    /** open the snooze sheet for it */
    val snooze: (Todo) -> Unit,
    /** delete a done todo */
    val delete: (Todo) -> Unit,
    /** pin or unpin it (not on a done todo) */
    val togglePin: (Todo) -> Unit,
    /** Next in a todo with text: start one above where it lands */
    val createAbove: () -> Unit,
    /** the tags to offer above the keyboard for this todo, or null when there are none */
    val tagSuggestions: (String, TagSuggestions?) -> Unit,
)

/**
 * One todo in a list, as inbox draws it: its dot (a tap marks it done, or a done one not done), its
 * styled text with the first line semibold (a field in its place while edited, opened at the tap),
 * its repeat, the marker of a snooze that ended, and on the right its wake time or the day it was
 * done. A swipe right snoozes (or makes a done or snoozed one active), left marks it done (or
 * deletes a done one); a long press pins or unpins it. [snoozed] is derived by the caller from its
 * ticking clock [nowMillis]; [continues] says whether Enter starts another todo, read once as
 * editing starts; [highlighted] tints it, as a todo a reminder opened.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodoRow(
    todo: Todo,
    shouldRequestFocus: Boolean,
    nowMillis: Long,
    snoozed: Boolean,
    actions: TodoRowActions,
    modifier: Modifier = Modifier,
    continues: Boolean = false,
    highlighted: Boolean = false,
    tagCounts: () -> Map<String, Tags.Known> = { emptyMap() },
) {
    val done = todo.state == TodoState.DONE
    val right = todoSwipe(todoSwipeAction(SwipeSide.START, done, snoozed))
    val left = todoSwipe(todoSwipeAction(SwipeSide.END, done, snoozed))
    val currentTodo by rememberUpdatedState(todo)
    val currentActions by rememberUpdatedState(actions)
    val run: (TodoSwipe) -> Unit = { swipe ->
        val acted = currentTodo
        when (swipe) {
            TodoSwipe.SNOOZE -> currentActions.snooze(acted)
            TodoSwipe.RESTORE -> currentActions.restore(acted)
            TodoSwipe.DONE -> currentActions.complete(acted)
            TodoSwipe.DELETE -> currentActions.delete(acted)
        }
    }
    // The moves a swipe let go with stay under the row until it settles: the action changes the todo at once.
    SwipeFrame(
        under = right to left,
        startEnabled = true,
        endEnabled = true,
        onSwipe = { side -> run(if (side == SwipeSide.START) right else left) },
        modifier = modifier,
        background = { state, (startMove, endMove) -> SwipeBackground(state, todoSwipeLook(startMove), todoSwipeLook(endMove)) },
    ) { swiping ->
        TodoRowBody(todo, shouldRequestFocus, nowMillis, snoozed, actions, listOf(right, left), run, continues, highlighted, tagCounts, swiping)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodoRowBody(
    todo: Todo,
    shouldRequestFocus: Boolean,
    nowMillis: Long,
    snoozed: Boolean,
    actions: TodoRowActions,
    swipes: List<TodoSwipe>,
    onSwipe: (TodoSwipe) -> Unit,
    continues: Boolean,
    highlighted: Boolean,
    tagCounts: () -> Map<String, Tags.Known>,
    swiping: Boolean,
) {
    val done = todo.state == TodoState.DONE
    val woke = !done && !snoozed && todo.snoozeUntil != null
    // At rest the row is a plain Text; tapping swaps in the editor (`editing` gates it).
    var editing by remember(todo.id) { mutableStateOf(false) }
    var fieldValue by remember(todo.id) { mutableStateOf(TextFieldValue(todo.text)) }
    // Tap offset into the text, or null if the tap missed it (→ caret to end).
    var caretFromTap by remember(todo.id) { mutableStateOf<Int?>(null) }
    // Where the link under the tap leads, or null off one; a tap on a link opens it, not the editor.
    var linkFromTap by remember(todo.id) { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val currentOpenLink by rememberUpdatedState<(String) -> Unit>({ href -> val _ = runCatching { uriHandler.openUri(href) } })
    var textLayoutResult by remember(todo.id) { mutableStateOf<TextLayoutResult?>(null) }
    var editorLayoutResult by remember(todo.id) { mutableStateOf<TextLayoutResult?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    var hasFocused by remember { mutableStateOf(false) }
    // Reset each time the editor opens; gates the blur handler so the field's initial unfocused callback isn't read as a blur.
    var focusedThisSession by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // rememberUpdatedState: the gesture blocks are keyed on todo.id, so they'd otherwise capture stale closures.
    val currentTodo by rememberUpdatedState(todo)
    val currentActions by rememberUpdatedState(actions)
    val pinLongPress by rememberUpdatedState<() -> Unit>({
        if (currentTodo.state != TodoState.DONE) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            currentActions.togglePin(currentTodo)
        }
    })

    // Enter edit mode with the caret at [caret] (clamped).
    val enterEdit: (Int) -> Unit = { caret ->
        val full = currentTodo.text
        fieldValue = TextFieldValue(full, TextRange(caret.coerceIn(0, full.length)))
        focusedThisSession = false
        editing = true
    }

    // Programmatic focus (new todo, scroll-to-focus): open the editor, caret at end.
    // !editing so it never clobbers a tap-opened editor's caret with end.
    LaunchedEffect(shouldRequestFocus) {
        if (shouldRequestFocus && !hasFocused && !editing) {
            fieldValue = TextFieldValue(todo.text, TextRange(todo.text.length))
            focusedThisSession = false
            editing = true
        }
    }
    LaunchedEffect(editing) {
        if (editing) {
            // Wait a frame so the just-composed field's FocusRequester is attached.
            withFrameNanos { }
            val _ = runCatching { focusRequester.requestFocus() }
        }
    }

    val colors = paper
    val fill by animateColorAsState(
        when {
            highlighted -> colors.accentSoft
            editing -> colors.raised
            else -> colors.raised.copy(alpha = 0f)
        },
        label = "todoFill",
    )
    // The check fills before the todo is marked done, so the tick shows even on a row that then leaves the list.
    val tick = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(done) { tick.animateTo(if (done) 1f else 0f, tween(TICK_MS)) }
    val toggleDone = {
        if (done) {
            currentActions.restore(currentTodo)
        } else if (!tick.isRunning) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch {
                tick.animateTo(1f, tween(TICK_MS))
                currentActions.complete(currentTodo)
            }
        }
    }
    // While editing, the text is plain, so its links have no actions.
    val linkActions = remember(todo.text, editing) {
        val hrefs = if (editing) emptyList() else findWebLinks(todo.text).map { it.href }.distinct()
        hrefs.map { href ->
            val name = if (hrefs.size > 1) " ${href.removePrefix("https://").removePrefix("http://")}" else ""
            CustomAccessibilityAction("Open link$name") { currentOpenLink(href); true }
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .swipeRaised(swiping)
            .background(if (swiping) colors.raised else fill)
            .semantics {
                customActions = swipes.distinct().map { swipe ->
                    CustomAccessibilityAction(swipe.label) {
                        onSwipe(swipe)
                        true
                    }
                } + listOfNotNull(
                    CustomAccessibilityAction(if (todo.pinned) "Unpin" else "Pin") {
                        currentActions.togglePin(currentTodo)
                        true
                    }.takeIf { !done },
                ) + linkActions
            }
            // combinedClickable (not detectTapGestures) so taps arbitrate with the swipe/scroll parents.
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Edit",
                onClick = {
                    val link = linkFromTap
                    if (!editing) {
                        if (link != null) currentOpenLink(link) else enterEdit(caretFromTap ?: currentTodo.text.length)
                    }
                    caretFromTap = null
                    linkFromTap = null
                },
                onLongClickLabel = if (done) null else if (todo.pinned) "Unpin" else "Pin",
                onLongClick = {
                    pinLongPress()
                    caretFromTap = null
                    linkFromTap = null
                },
            )
            .padding(start = 14.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
    ) {
        SelectDot(label = if (done) "Mark not done" else "Mark done", onTap = toggleDone) {
            TodoCheck(tick.value, snoozed = snoozed && !done, pinned = todo.pinned && !done)
        }
        // At least the check's height, so a single line sits centered beside it.
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).padding(vertical = 10.dp),
        ) {
            // Shared by the display Text and editor so entering edit doesn't shift the text.
            val textColor = if (done) colors.textSecondary else colors.text
            val textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = textColor,
                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
            )
            val placeholderStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textSecondary)
            val tagColor = colors.accent
            val inlineStyle = remember(textColor, tagColor) { InlineStyleTransformation(textColor, tagColor, firstLine = true) }
            if (editing) {
                // Fixed for the whole edit: changing it restarts the keyboard's input mid-word.
                val imeAction = remember { if (continues) ImeAction.Next else ImeAction.Done }
                val applyEdit: (TextFieldValue) -> Unit = { newValue ->
                    fieldValue = newValue
                    currentActions.editText(todo.id, newValue.text)
                }
                // What Enter does, from the keyboard's action key or sent as a line break.
                val enter = {
                    if (imeAction == ImeAction.Next && fieldValue.text.isNotBlank()) currentActions.createAbove() else focusManager.clearFocus()
                }
                @Suppress("DEPRECATION") // The state-based field has no VisualTransformation.
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { newValue ->
                        val selected = fieldValue.selection
                        if (isEnterAsText(fieldValue.text, selected.start, selected.end, newValue.text)) enter() else applyEdit(newValue)
                    },
                    onTextLayout = { editorLayoutResult = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .tagChips(fieldValue.text, { editorLayoutResult }, tagColor)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (event.key == Key.Enter && event.isShiftPressed && event.type == KeyEventType.KeyDown) {
                                val selected = fieldValue.selection
                                val broken = fieldValue.text.replaceRange(selected.min, selected.max, "\n")
                                applyEdit(TextFieldValue(broken, TextRange(selected.min + 1)))
                                true
                            } else {
                                false
                            }
                        }
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                hasFocused = true
                                focusedThisSession = true
                                currentActions.focused(todo.id)
                            } else if (focusedThisSession) {
                                editing = false
                                currentActions.blurred(todo.id)
                            }
                        },
                    textStyle = textStyle,
                    visualTransformation = inlineStyle,
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = imeAction),
                    keyboardActions = KeyboardActions(onNext = { enter() }, onDone = { enter() }),
                    decorationBox = { innerTextField ->
                        if (fieldValue.text.isEmpty()) {
                            Text(text = "Enter todo...", style = placeholderStyle)
                        }
                        innerTextField()
                    },
                )
                val selection = fieldValue.selection
                val typedTag = if (selection.collapsed) Tags.typing(fieldValue.text, selection.start) else null
                val suggestedTags = if (typedTag == null) emptyList() else Tags.suggest(tagCounts(), todo.text, typedTag.prefix)
                val currentField by rememberUpdatedState(fieldValue)
                val currentApplyEdit by rememberUpdatedState(applyEdit)
                DisposableEffect(suggestedTags) {
                    currentActions.tagSuggestions(
                        todo.id,
                        if (suggestedTags.isEmpty()) {
                            null
                        } else {
                            TagSuggestions(suggestedTags) { name ->
                                val field = currentField
                                val caret = field.selection.start
                                Tags.typing(field.text, caret)?.let { typed ->
                                    val (completed, newCaret) = Tags.complete(field.text, typed, caret, name)
                                    currentApplyEdit(TextFieldValue(completed, TextRange(newCaret)))
                                }
                            }
                        },
                    )
                    onDispose { currentActions.tagSuggestions(todo.id, null) }
                }
            } else {
                Text(
                    text = if (todo.text.isEmpty()) {
                        AnnotatedString("Enter todo...")
                    } else {
                        remember(todo.text, textColor, tagColor) {
                            styledTodoText(todo.text, textColor, tagColor, linkColor = tagColor, firstLine = true)
                        }
                    },
                    style = if (todo.text.isEmpty()) placeholderStyle else textStyle,
                    onTextLayout = { textLayoutResult = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .tagChips(todo.text, { textLayoutResult }, tagColor)
                        .pointerInput(todo.id) {
                            // Passive Initial-pass observer: never reads isConsumed (the parent
                            // clickable consumes the down, which would falsely read as cancel),
                            // only drops the caret if the gesture turns into a drag (slop exceeded).
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                caretFromTap = textLayoutResult?.getOffsetForPosition(down.position)
                                linkFromTap = textLayoutResult?.let { webLinkAt(it, down.position) }
                                val slop = viewConfiguration.touchSlop
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    if ((change.position - down.position).getDistance() > slop) {
                                        caretFromTap = null
                                        linkFromTap = null
                                        break
                                    }
                                }
                            }
                        },
                )
            }
            val repeat = todo.repeat
            if (!done && repeat != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Repeat, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                    Text(
                        remember(repeat) { repeat.text() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val until = todo.snoozeUntil?.let(LocalDateTimeUtil::toEpochMillis)
            // A woken todo's marker sits under its text.
            if (woke && until != null) {
                SnoozedMarker(remember(until, nowMillis) { lapsedMarker(until, nowMillis) }, Modifier.padding(top = 4.dp))
            }
        }
        Box(Modifier.padding(top = 14.dp)) {
            val until = todo.snoozeUntil?.let(LocalDateTimeUtil::toEpochMillis)
            when {
                snoozed && until != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = colors.snooze, modifier = Modifier.size(14.dp))
                    Text(
                        remember(until, nowMillis) { formatWakeTime(until, nowMillis) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.snooze,
                    )
                }
                done -> Text(
                    remember(todo.position, todo.modifiedAt, nowMillis) { formatListDate(Position.keyTime(todo.ownKey()), nowMillis) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

/**
 * A todo's mark: a small dot, a clock while snoozed, a pin while pinned, and a check filling from
 * its middle as [filled] goes from 0 to 1 (done).
 */
@Composable
private fun TodoCheck(filled: Float, snoozed: Boolean, pinned: Boolean) {
    val colors = paper
    when {
        // A pinned snoozed todo keeps its clock, drawn in the pin's color.
        filled == 0f && snoozed -> Icon(
            Icons.Outlined.Schedule,
            contentDescription = if (pinned) "Pinned" else null,
            tint = if (pinned) colors.accent else colors.snooze,
            modifier = Modifier.size(MARK_SIZE),
        )
        filled == 0f && pinned -> Icon(Icons.Outlined.PushPin, contentDescription = "Pinned", tint = colors.accent, modifier = Modifier.size(MARK_SIZE))
        filled == 0f -> Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
            Box(Modifier.size(8.dp).background(colors.borderStrong, CircleShape))
        }
        else -> Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
            Box(Modifier.size(MARK_SIZE).scale(filled).background(colors.done, CircleShape))
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp).graphicsLayer { alpha = filled },
            )
        }
    }
}

/** The dot left of a todo: a 48 dp tap area that runs [onTap], read out as [label]. A press here never edits the row. */
@Composable
private fun SelectDot(label: String, onTap: () -> Unit, mark: @Composable () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val interactions = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .indication(interactions, ripple(bounded = false, radius = 20.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        val press = PressInteraction.Press(offset)
                        interactions.emit(press)
                        val released = tryAwaitRelease()
                        interactions.emit(
                            if (released) {
                                PressInteraction.Release(press)
                            } else {
                                PressInteraction.Cancel(press)
                            },
                        )
                    },
                    onTap = { tap() },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                onClick(label) {
                    tap()
                    true
                }
            },
    ) {
        mark()
    }
}

/** The pill on a todo whose snooze ended, in snooze's soft tint. */
@Composable
internal fun SnoozedMarker(text: String, modifier: Modifier = Modifier) {
    val colors = paper
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .height(24.dp)
            .background(colors.snoozeSoft, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp),
    ) {
        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = colors.onSnoozeSoft, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.onSnoozeSoft)
    }
}
