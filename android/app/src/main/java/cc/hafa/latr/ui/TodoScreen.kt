package cc.hafa.latr.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.scrollByOffset
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.data.restored
import cc.hafa.latr.notify.Notifier
import cc.hafa.latr.notify.SnoozeAlarm
import cc.hafa.latr.notify.staleReminders
import cc.hafa.latr.notify.todoSnoozeEnd
import cc.hafa.latr.ui.auth.AccountBottomSheet
import cc.hafa.latr.ui.auth.AuthManager
import cc.hafa.latr.ui.auth.AuthState
import cc.hafa.latr.ui.auth.ProfilePhoto
import cc.hafa.latr.ui.auth.SignInBottomSheet
import cc.hafa.latr.ui.auth.isSignedIn
import cc.hafa.latr.ui.auth.photoUrl
import cc.hafa.latr.ui.auth.rememberAuthState
import cc.hafa.latr.ui.theme.LatrTheme
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Tags
import cc.hafa.latr.util.findWebLinks
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId

private const val DAY_MILLIS = 24L * 60 * 60 * 1000

private fun StatusFilter.displayName(): String =
    name.lowercase().replaceFirstChar { it.uppercase() }

private fun StatusFilter.icon(): ImageVector = when (this) {
    StatusFilter.ALL -> Icons.AutoMirrored.Rounded.List
    StatusFilter.ACTIVE -> Icons.Rounded.RadioButtonUnchecked
    StatusFilter.SNOOZED -> Icons.Rounded.Schedule
    StatusFilter.DONE -> Icons.Rounded.CheckCircle
}

private sealed class ListEntry {
    data class Header(val label: String, val count: Int) : ListEntry()
    data class Row(val todo: Todo) : ListEntry()
}

private fun entriesFor(todos: List<Todo>, filter: StatusFilter, searching: Boolean, nowMillis: Long): List<ListEntry> =
    if (searching) {
        todos.map { ListEntry.Row(it) }
    } else {
        groupForFilter(todos, filter, nowMillis).flatMap { group ->
            listOf(ListEntry.Header(group.label, group.todos.size)) + group.todos.map { ListEntry.Row(it) }
        }
    }

/** Horizontal drag pages [pagerState] to flip the filter; drags within [EDGE_REJECT_DP] of a screen edge defer to the OS back-gesture. */
@Composable
private fun Modifier.filterSwipe(
    pagerState: PagerState,
    scope: CoroutineScope
): Modifier {
    var dragStartPage by remember { mutableIntStateOf(0) }
    var leftInWindowPx by remember { mutableFloatStateOf(0f) }
    var rejectGesture by remember { mutableStateOf(false) }
    val edgePx = with(LocalDensity.current) { EDGE_REJECT_DP.dp.toPx() }
    val windowWidthPx = LocalWindowInfo.current.containerSize.width
    return this
        .onGloballyPositioned { leftInWindowPx = it.positionInWindow().x }
        .draggable(
            state = rememberDraggableState { delta ->
                if (!rejectGesture) {
                    scope.launch { pagerState.scrollBy(-delta * 1.5f) }
                }
            },
            orientation = Orientation.Horizontal,
            onDragStarted = { startedPosition ->
                val x = leftInWindowPx + startedPosition.x
                rejectGesture = x < edgePx || x > windowWidthPx - edgePx
                if (!rejectGesture) dragStartPage = pagerState.currentPage
            },
            onDragStopped = { velocity ->
                if (!rejectGesture) {
                    val target = when {
                        pagerState.currentPage > dragStartPage ->
                            (dragStartPage + 1).coerceAtMost(TAB_ORDER.size - 1)
                        pagerState.currentPage < dragStartPage ->
                            (dragStartPage - 1).coerceAtLeast(0)
                        velocity < -800f ->
                            (dragStartPage + 1).coerceAtMost(TAB_ORDER.size - 1)
                        velocity > 800f ->
                            (dragStartPage - 1).coerceAtLeast(0)
                        else -> dragStartPage
                    }
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
                rejectGesture = false
            }
        )
}

private const val EDGE_REJECT_DP = 24
private const val CORNER_MAX_DP = 16
private const val CORNER_RAMP_DP = 24

// How long after a todo's edit starts it is kept in view even when off screen.
private const val FOLLOW_MS = 1_500L

// The lists a reminder's todo is looked for in, first match opened.
private val OPEN_ORDER = listOf(StatusFilter.ACTIVE, StatusFilter.SNOOZED, StatusFilter.DONE, StatusFilter.ALL)

// How long a reminder's tap waits for its todo to show up in the list.
private const val OPEN_WAIT_MS = 5_000L

// How long the todo a reminder opened stays lit, how strongly, and how fast the light fades.
private const val HIGHLIGHT_MS = 1_500L
private const val HIGHLIGHT_ALPHA = 0.16f
private const val HIGHLIGHT_FADE_MS = 400

// What keeps the todo being edited in view: its index (-1 until listed), the end of the list's
// unobscured area, the row's height (null while off screen), and whether the list is scrolling.
private data class EditedPlace(val index: Int, val end: Int, val size: Int?, val scrolling: Boolean)

/** Whether the user has scrolled a list by hand: a drag, a mouse wheel or trackpad, the keys, or TalkBack. */
private class UserScrolls {
    /** Whether the user scrolled since this was last cleared. */
    var scrolled = false

    /** Notices the drags, wheels and keys that scroll the list, which all pass through nested scrolling. */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available != Offset.Zero) scrolled = true
            return Offset.Zero
        }
    }
}

// An accessibility service's scrolls skip nested scrolling, so the list's own scroll actions are
// replaced by ones that note it first and then scroll the same way.
private fun Modifier.userScrolls(scrolls: UserScrolls, listState: LazyListState, scope: CoroutineScope): Modifier =
    nestedScroll(scrolls.connection).semantics {
        scrollBy { _, by ->
            scrolls.scrolled = true
            scope.launch { listState.animateScrollBy(by) }
            true
        }
        scrollByOffset { offset ->
            scrolls.scrolled = true
            Offset(0f, listState.animateScrollBy(offset.y))
        }
        scrollToIndex { index ->
            scrolls.scrolled = true
            scope.launch { listState.scrollToItem(index) }
            true
        }
    }

// Bring item [index] into view: scrolled to when off screen or cut off at the top, else lifted clear of the bar.
private suspend fun LazyListState.reveal(index: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null || item.offset < info.viewportStartOffset) {
        scrollToItem(index)
    } else {
        scrollBy(overflowPastBar(this, index))
    }
}

/** How far item [index]'s bottom sits below the list's unobscured area (0 if clear or not laid out). */
private fun overflowPastBar(listState: LazyListState, index: Int): Float {
    val layout = listState.layoutInfo
    val item = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return 0f
    val visibleEnd = layout.viewportEndOffset - layout.afterContentPadding
    return (item.offset + item.size - visibleEnd).coerceAtLeast(0).toFloat()
}

// The horizontal swipe (row dismiss and filter pager) needs this multiple of the
// base touch-slop, so a drag must be clearly horizontal to beat the list's scroll.
private const val SWIPE_SLOP_MULTIPLIER = 2f

private fun inflatedSlop(base: ViewConfiguration): ViewConfiguration =
    object : ViewConfiguration by base {
        override val touchSlop: Float get() = base.touchSlop * SWIPE_SLOP_MULTIPLIER
    }

@Composable
private fun TopBar(
    title: String,
    count: Int?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchOpen: Boolean,
    onSearchOpenChange: (Boolean) -> Unit,
    isSignedIn: Boolean,
    profilePhotoUrl: String?,
    onAccountClick: () -> Unit,
    onSignInClick: () -> Unit,
    onClearAll: (() -> Unit)?,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = if (searchOpen) 4.dp else 20.dp, end = 8.dp, top = 8.dp)
    ) {
        AnimatedContent(targetState = searchOpen, label = "topBar", modifier = Modifier.weight(1f)) { open ->
            if (open) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        onSearchQueryChange("")
                        onSearchOpenChange(false)
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search")
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                "Search",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val searchTextColor = MaterialTheme.colorScheme.onSurface
                        val searchTagColor = MaterialTheme.colorScheme.primary
                        val searchStyle = remember(searchTextColor, searchTagColor) {
                            InlineStyleTransformation(searchTextColor, searchTagColor, tagsOnly = true)
                        }
                        var searchLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = searchTextColor),
                            visualTransformation = searchStyle,
                            onTextLayout = { searchLayout = it },
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tagChips(searchQuery, { searchLayout }, searchTagColor)
                                .focusRequester(focusRequester)
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    runCatching { focusRequester.requestFocus() }
                }
            } else {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (count != null && count > 0) {
                        Text(
                            count.toString(),
                            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }
        }
        if (!searchOpen) {
            if (onClearAll != null) {
                TextButton(onClick = onClearAll) { Text("Clear all") }
            }
            IconButton(onClick = { onSearchOpenChange(true) }) {
                Icon(Icons.Rounded.Search, contentDescription = "Search")
            }
        }
        IconButton(onClick = if (isSignedIn) onAccountClick else onSignInClick) {
            if (isSignedIn) {
                ProfilePhoto(url = profilePhotoUrl, size = 32.dp)
            } else {
                Icon(
                    Icons.Rounded.AccountCircle,
                    contentDescription = "Sign in",
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FilterToolbar(
    selected: StatusFilter,
    onSelect: (StatusFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
        modifier = modifier
            .height(64.dp)
            .focusProperties { canFocus = false }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            TAB_ORDER.forEach { filter ->
                val isSelected = filter == selected
                val background by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    label = "filterBackground",
                )
                val content = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(background)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(filter) })
                        .animateContentSize()
                        .padding(horizontal = if (isSelected) 16.dp else 12.dp)
                ) {
                    Icon(
                        filter.icon(),
                        contentDescription = if (isSelected) null else filter.displayName(),
                        tint = content,
                    )
                    if (isSelected) {
                        Text(
                            filter.displayName(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = content,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UndoSnackbar(label: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 8.dp)
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp), modifier = Modifier.weight(1f))
            TextButton(onClick = onUndo) {
                Text("Undo", color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EmptyState(filter: StatusFilter, searchQuery: String) {
    val (title, hint) = when {
        searchQuery.isNotBlank() -> "No matches" to "Nothing matches \"$searchQuery\""
        filter == StatusFilter.ACTIVE -> "Nothing to do" to "Tap + to add a todo"
        filter == StatusFilter.SNOOZED -> "Nothing snoozed" to "Swipe a todo right to snooze it"
        filter == StatusFilter.DONE -> "Nothing done yet" to "Swipe a todo left to complete it"
        else -> "No todos yet" to "Tap + to add one"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            filter.icon(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GroupHeader(label: String, count: Int, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
fun TodoScreen(
    viewModel: TodoViewModel,
    modifier: Modifier = Modifier,
    authManager: AuthManager? = null,
    // The todo a tapped reminder asks to show, and the call marking it shown.
    openTodoId: String? = null,
    onTodoOpened: (String) -> Unit = {},
) {
    val todos by viewModel.todos.collectAsState()
    val focusId by viewModel.focusId.collectAsState()
    val snoozePartitions by viewModel.snoozePartitions.collectAsState()
    val snoozePickLog by viewModel.snoozePickLog.collectAsState()

    val undoVisible by viewModel.undoVisible.collectAsState()
    val undoLabel by viewModel.undoLabel.collectAsState()
    val signOutPending by viewModel.signOutPending.collectAsState()

    var showSnoozeSheet by remember { mutableStateOf(false) }
    var todoToSnooze by remember { mutableStateOf<Todo?>(null) }
    val authState = rememberAuthState(authManager)
    var showSignInSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val askNotifications = rememberNotificationAsk()

    // The alarm follows the snoozes as this phone sees them change; reminders for todos done or
    // snoozed again since go.
    val snoozeEnds = remember(todos) { todos?.mapNotNull(::todoSnoozeEnd)?.toSet() }
    LaunchedEffect(snoozeEnds) {
        if (snoozeEnds != null) SnoozeAlarm.checkSoon(context)
    }
    LaunchedEffect(todos) {
        val live = todos ?: return@LaunchedEffect
        val shown = Notifier.shownTags(context)
        if (shown.isNotEmpty()) {
            Notifier.cancelTags(context, staleReminders(shown, live, System.currentTimeMillis(), ZoneId.systemDefault()))
        }
    }

    TodoScreenContent(
        todos = todos,
        focusId = focusId,
        onCreateTodo = { viewModel.createTodo() },
        onCreateTodoAbove = { viewModel.createTodoAbove() },
        onUpdateTodo = { todo, touch -> viewModel.updateTodo(todo, touch) },
        onEditText = { id, text -> viewModel.editText(id, text) },
        onDeleteTodo = { viewModel.deleteTodo(it) },
        onSwipeDeleteTodo = { viewModel.deleteTodoUndoable(it) },
        onCompleteTodo = { viewModel.completeUndoable(it) },
        onTodoFocused = { todoId -> viewModel.setFocusId(todoId) },
        onTodoBlurred = { todoId -> viewModel.clearFocusId(todoId) },
        onClearFocus = { viewModel.clearFocus() },
        onRequestSnooze = { todo ->
            if (!viewModel.wasErased(todo.id)) {
                todoToSnooze = todo
                showSnoozeSheet = true
            }
        },
        onClearAllDone = { viewModel.clearAllDone() },
        onUndoLastDelete = { viewModel.undoLastAction() },
        undoVisible = undoVisible,
        undoLabel = undoLabel,
        onFilterChangeStarted = { viewModel.filterChangeStarted() },
        onFilterChanged = { viewModel.filterChanged() },
        isSignedIn = authState.isSignedIn,
        profilePhotoUrl = authState.photoUrl,
        onSignInClick = { showSignInSheet = true },
        onAccountClick = { showAccountSheet = true },
        openTodoId = openTodoId,
        onTodoOpened = onTodoOpened,
        modifier = modifier
    )

    if (showSnoozeSheet) {
        SnoozeBottomSheet(
            onDismiss = {
                showSnoozeSheet = false
                todoToSnooze = null
            },
            onSnoozeSelected = { isoDateTime, source, pickedKey, pickLogKey ->
                val snoozed = todoToSnooze?.let { todo ->
                    viewModel.snoozeUndoable(todo, isoDateTime, source, pickedKey, pickLogKey)
                } ?: false
                if (snoozed) askNotifications()
                snoozed
            },
            onRepeatSaved = { repeat ->
                todoToSnooze?.let { todo -> viewModel.setRepeat(todo, repeat) }
            },
            partitions = snoozePartitions,
            todoText = todoToSnooze?.text.orEmpty(),
            repeat = todoToSnooze?.repeat,
        )
    }

    if (showSignInSheet) {
        SignInBottomSheet(
            onSignIn = {
                viewModel.signIn { result ->
                    if (result.isFailure) {
                        Toast.makeText(
                            context,
                            "Sign-in didn't complete, or syncing this device's edits " +
                                "failed — nothing was lost, but edits and deletes made " +
                                "while signed out may not have synced. Sign out and back " +
                                "in to retry.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismiss = { showSignInSheet = false }
        )
    }

    if (showAccountSheet) {
        val signedIn = authState as? AuthState.SignedIn
        if (signedIn != null) {
            val isAdmin by produceState(false, signedIn) { value = authManager?.isAdmin() == true }
            AccountBottomSheet(
                authState = signedIn,
                pickLogEnabled = snoozePickLog == true,
                onPickLogChange = { viewModel.setSnoozePickLog(it) },
                isAdmin = isAdmin,
                loadPickCounts = { viewModel.loadGlobalPicks() },
                onSignOut = { viewModel.signOut() },
                onDeleteAccount = { keep ->
                    viewModel.deleteAccount(keep) { result ->
                        if (result.isFailure) {
                            Toast.makeText(
                                context,
                                "Account deletion didn't finish — some remote data " +
                                    "may already be gone. Please try again.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                },
                onDismiss = { showAccountSheet = false }
            )
        }
    }

    if (signOutPending) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissSignOutPending() },
            title = { Text("Changes haven't synced") },
            text = {
                Text(
                    "Some changes on this device haven't reached your account yet. " +
                        "Signing out now drops them."
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.signOut(force = true) }) {
                    Text("Sign out now")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSignOutPending() }) {
                    Text("Wait")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TodoScreenContent(
    // null = pre-first-snapshot (show spinner); a non-null empty list is a genuine empty state.
    todos: List<Todo>?,
    modifier: Modifier = Modifier,
    focusId: String? = null,
    onCreateTodo: () -> Unit,
    // Enter in a todo with text: a new one just above where it lands.
    onCreateTodoAbove: () -> Unit = onCreateTodo,
    onUpdateTodo: (Todo, Boolean) -> Unit,
    onDeleteTodo: (Todo) -> Unit,
    // Text typed into a todo (its id and the text); its time changes only once the edit ends.
    onEditText: (String, String) -> Unit = { _, _ -> },
    onSwipeDeleteTodo: (Todo) -> Unit = onDeleteTodo,
    onCompleteTodo: (Todo) -> Unit = {
        onUpdateTodo(it.copy(state = TodoState.DONE, snoozeUntil = null), true)
    },
    onTodoFocused: (String) -> Unit,
    onTodoBlurred: (String) -> Unit = {},
    onClearFocus: () -> Unit = {},
    onRequestSnooze: (Todo) -> Unit,
    onClearAllDone: (() -> Unit)? = null,
    onUndoLastDelete: (() -> Unit)? = null,
    undoVisible: Boolean = false,
    undoLabel: String = "",
    onFilterChangeStarted: () -> Unit = {},
    onFilterChanged: () -> Unit = {},
    isSignedIn: Boolean = false,
    profilePhotoUrl: String? = null,
    onSignInClick: () -> Unit = {},
    onAccountClick: () -> Unit = {},
    initialStatusFilter: StatusFilter = StatusFilter.ACTIVE,
    // A todo to show: its list opens, scrolled to it, and it lights up for a moment.
    openTodoId: String? = null,
    onTodoOpened: (String) -> Unit = {},
) {
    var isRefreshing by remember { mutableStateOf(false) }
    // Nothing writes to a todo when its snooze lapses, so this has to advance itself.
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val tagCounts = remember(todos) { Tags.count(todos.orEmpty().map { it.text }) }
    // Keyed by the todo offering them, so a row closing can't clear the next row's.
    var tagSuggestions by remember { mutableStateOf<Pair<String, TagSuggestions>?>(null) }
    val hapticFeedback = LocalHapticFeedback.current
    val pullToRefreshState = rememberPullToRefreshState()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var savedPage by rememberSaveable { mutableIntStateOf(TAB_ORDER.indexOf(initialStatusFilter)) }
    val pagerState = rememberPagerState(initialPage = savedPage) { TAB_ORDER.size }
    val statusFilter = TAB_ORDER[pagerState.settledPage]
    val cacheWindow = remember { LazyLayoutCacheWindow(ahead = 300.dp, behind = 150.dp) }
    val listStates = TAB_ORDER.map { rememberLazyListState(cacheWindow) }

    LaunchedEffect(pagerState.settledPage) {
        savedPage = pagerState.settledPage
    }

    val heldPlace = remember { HeldPlace() }
    val placedTodos = remember(todos, focusId) { heldPlace.place(todos.orEmpty(), focusId) }
    val filteredTodosByFilter = remember(placedTodos, searchQuery, nowMillis) {
        val liveById = todos.orEmpty().associateBy { it.id }
        TAB_ORDER.associateWith { filter ->
            placedTodos.filterAndSort(filter, searchQuery, nowMillis).map { liveById[it.id] ?: it }
        }
    }
    val entriesByFilter = remember(filteredTodosByFilter, nowMillis) {
        filteredTodosByFilter.mapValues { (filter, list) ->
            entriesFor(list, filter, searchQuery.isNotBlank(), nowMillis)
        }
    }
    val filteredTodos = filteredTodosByFilter[statusFilter] ?: emptyList()

    // Wake at the soonest snooze so its row moves itself out of Snoozed.
    LaunchedEffect(todos, nowMillis) {
        val nextExpiry = todos.orEmpty()
            .filter { it.state != TodoState.DONE }
            .mapNotNull { it.snoozeUntil?.let(LocalDateTimeUtil::toEpochMillis) }
            .filter { it > nowMillis }
            .minOrNull() ?: return@LaunchedEffect
        delay((nextExpiry - System.currentTimeMillis()).coerceAtLeast(100L).milliseconds)
        nowMillis = System.currentTimeMillis()
    }

    // A filter change drops older undos but keeps one armed by the edit it ends (a todo left blank).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.drop(1).collect { onFilterChangeStarted() }
    }
    var previousFilter by remember { mutableStateOf<StatusFilter?>(null) }
    LaunchedEffect(statusFilter) {
        if (previousFilter != null) {
            onFilterChanged()
            focusManager.clearFocus()
            onClearFocus()
        }
        previousFilter = statusFilter
    }

    // Clear focus when app is backgrounded
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        focusManager.clearFocus()
        onClearFocus()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        nowMillis = System.currentTimeMillis()
    }

    // Clear focus on back press
    BackHandler(enabled = focusId != null) {
        focusManager.clearFocus()
        onClearFocus()
    }

    BackHandler(enabled = focusId == null && searchOpen) {
        searchQuery = ""
        searchOpen = false
    }

    // Clear focus when keyboard is dismissed (e.g. swipe down)
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (!imeVisible && focusId != null) {
            focusManager.clearFocus()
            onClearFocus()
        }
    }

    // Use rememberUpdatedState so snapshotFlow reads current list, not a stale capture
    val currentEntries by rememberUpdatedState(entriesByFilter[statusFilter] ?: emptyList())

    // Scroll to the focused todo and keep it clear of the floating bar over the list's bottom padding
    // as the keyboard comes and the row grows. For a moment after the edit starts it is brought
    // back even from off screen (as when its field taking focus cuts the scroll to it short), unless
    // the user scrolls the list meanwhile.
    val userScrolls = remember { UserScrolls() }
    LaunchedEffect(focusId, pagerState.settledPage) {
        if (focusId != null) {
            val listState = listStates[pagerState.settledPage]
            var following = true
            userScrolls.scrolled = false
            launch {
                delay(FOLLOW_MS.milliseconds)
                following = false
            }
            snapshotFlow {
                val index = currentEntries.indexOfFirst { it is ListEntry.Row && it.todo.id == focusId }
                val layout = listState.layoutInfo
                EditedPlace(
                    index = index,
                    end = layout.viewportEndOffset - layout.afterContentPadding,
                    size = layout.visibleItemsInfo.firstOrNull { it.index == index }?.size,
                    scrolling = listState.isScrollInProgress,
                )
            }
                .filter { place ->
                    place.index >= 0 && !place.scrolling &&
                        (place.size != null || (following && !userScrolls.scrolled))
                }
                .distinctUntilChanged()
                .collect { place -> listState.reveal(place.index) }
        }
    }

    // Wait for the todo to load (and sync, when it changed elsewhere), then open the first list
    // holding it, scroll to it and light it up.
    var highlightedId by remember { mutableStateOf<String?>(null) }
    val currentTodos by rememberUpdatedState(todos)
    val currentEntriesByFilter by rememberUpdatedState(entriesByFilter)
    LaunchedEffect(openTodoId) {
        val todoId = openTodoId ?: return@LaunchedEffect
        val loaded = withTimeoutOrNull(OPEN_WAIT_MS.milliseconds) {
            snapshotFlow { currentTodos }.first { list -> list?.any { it.id == todoId } == true }
        }
        if (loaded != null) {
            focusManager.clearFocus()
            onClearFocus()
            searchQuery = ""
            searchOpen = false
            nowMillis = System.currentTimeMillis()
            withFrameNanos { }
            val filter = OPEN_ORDER.firstOrNull { filter ->
                currentEntriesByFilter[filter].orEmpty().any { it is ListEntry.Row && it.todo.id == todoId }
            }
            if (filter != null) {
                val page = TAB_ORDER.indexOf(filter)
                pagerState.scrollToPage(page)
                withFrameNanos { }
                val index = currentEntriesByFilter[filter].orEmpty().indexOfFirst { it is ListEntry.Row && it.todo.id == todoId }
                if (index >= 0) listStates[page].animateScrollToItem(index)
                highlightedId = todoId
            }
        }
        onTodoOpened(todoId)
    }
    LaunchedEffect(highlightedId) {
        if (highlightedId != null) {
            delay(HIGHLIGHT_MS.milliseconds)
            highlightedId = null
        }
    }

    LaunchedEffect(pullToRefreshState) {
        var wasAtThreshold = false
        snapshotFlow { pullToRefreshState.distanceFraction }
            .collect { fraction ->
                val isAtThreshold = fraction >= 1f
                if (isAtThreshold && !wasAtThreshold) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                wasAtThreshold = isAtThreshold
            }
    }

    val clearAll: (() -> Unit)? =
        if (statusFilter == StatusFilter.DONE && filteredTodos.isNotEmpty() && onClearAllDone != null) {
            {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                focusManager.clearFocus()
                onClearFocus()
                onClearAllDone()
            }
        } else {
            null
        }

    Scaffold(
        modifier = modifier.imePadding(),
        topBar = {
            Box(modifier = Modifier.statusBarsPadding()) {
                TopBar(
                    title = statusFilter.displayName(),
                    count = if (todos == null) null else filteredTodos.size,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    searchOpen = searchOpen,
                    onSearchOpenChange = { searchOpen = it },
                    isSignedIn = isSignedIn,
                    profilePhotoUrl = profilePhotoUrl,
                    onAccountClick = onAccountClick,
                    onSignInClick = onSignInClick,
                    onClearAll = clearAll,
                )
            }
        },
        bottomBar = {
            val offeredTags = tagSuggestions?.second
            Column {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                AnimatedVisibility(
                    visible = undoVisible,
                    enter = slideInVertically { it / 2 } + fadeIn(),
                    exit = slideOutVertically { it / 2 } + fadeOut(),
                ) {
                    UndoSnackbar(
                        label = undoLabel,
                        onUndo = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            onUndoLastDelete?.invoke()
                        },
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val toolbarBaseSlop = LocalViewConfiguration.current
                    val toolbarSlop = remember(toolbarBaseSlop) { inflatedSlop(toolbarBaseSlop) }
                    CompositionLocalProvider(LocalViewConfiguration provides toolbarSlop) {
                        FilterToolbar(
                            selected = statusFilter,
                            onSelect = { filter ->
                                scope.launch { pagerState.animateScrollToPage(TAB_ORDER.indexOf(filter)) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .filterSwipe(pagerState, scope)
                        )
                    }
                    FloatingActionButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            searchQuery = ""
                            searchOpen = false
                            scope.launch { pagerState.animateScrollToPage(DEFAULT_TAB) }
                            onCreateTodo()
                        },
                        shape = RoundedCornerShape(16.dp),
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
                        modifier = Modifier
                            .size(64.dp)
                            .focusProperties { canFocus = false }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add todo")
                    }
                }
            }
            if (offeredTags != null && imeVisible) {
                TagBar(offeredTags)
            }
            }
        }
    ) { innerPadding ->
        // filterSwipe reads the inflated slop; the pager's list content is restored to base
        // below, so vertical scroll stays responsive while paging needs a clearly horizontal drag.
        val baseSlop = LocalViewConfiguration.current
        val pagerSlop = remember(baseSlop) { inflatedSlop(baseSlop) }
        CompositionLocalProvider(LocalViewConfiguration provides pagerSlop) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .filterSwipe(pagerState, scope)
        ) {
            CompositionLocalProvider(LocalViewConfiguration provides baseSlop) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                val pageFilter = TAB_ORDER[pageIndex]
                val pageEntries = entriesByFilter[pageFilter] ?: emptyList()

                PullToRefreshBox(
                    state = pullToRefreshState,
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            isRefreshing = true
                            nowMillis = System.currentTimeMillis()
                            delay(500.milliseconds)
                            isRefreshing = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            focusManager.clearFocus()
                        }
                ) {
                    if (todos == null) {
                        // Pre-first-snapshot: spinner, not a false "no todos".
                        CircularProgressIndicator(Modifier.align(Alignment.Center))
                    } else if (pageEntries.isEmpty()) {
                        Box(Modifier.padding(bottom = innerPadding.calculateBottomPadding())) {
                            EmptyState(filter = pageFilter, searchQuery = searchQuery)
                        }
                    } else {
                        LazyColumn(
                            state = listStates[pageIndex],
                            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (focusId != null) {
                                        Modifier.userScrolls(userScrolls, listStates[pageIndex], scope)
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            items(
                                pageEntries,
                                key = { entry ->
                                    when (entry) {
                                        is ListEntry.Header -> "header:${entry.label}"
                                        is ListEntry.Row -> entry.todo.id
                                    }
                                },
                                contentType = { entry -> if (entry is ListEntry.Header) "header" else "todo" },
                            ) { entry ->
                                when (entry) {
                                    is ListEntry.Header -> GroupHeader(entry.label, entry.count, Modifier.animateItem())
                                    is ListEntry.Row -> {
                                        val todo = entry.todo
                                        val snoozed = todo.isSnoozed(nowMillis)
                                        val highlight by animateFloatAsState(
                                            if (todo.id == highlightedId) HIGHLIGHT_ALPHA else 0f,
                                            animationSpec = tween(HIGHLIGHT_FADE_MS),
                                            label = "highlight",
                                        )
                                        val highlightColor = MaterialTheme.colorScheme.primary
                                        TodoItem(
                                            todo = todo,
                                            shouldRequestFocus = todo.id == focusId,
                                            snoozed = snoozed,
                                            continues = pageFilter == StatusFilter.ACTIVE && !snoozed &&
                                                todo.state != TodoState.DONE && searchQuery.isBlank(),
                                            onFocused = onTodoFocused,
                                            onBlurred = onTodoBlurred,
                                            onUpdate = { updatedTodo, touchModifiedAt ->
                                                // Snoozed-ness, not raw snoozeUntil: a swipe-reactivate
                                                // only moves that, but so does editing an unsnoozed row —
                                                // and that must not kick you out of the editor.
                                                if (updatedTodo.state != todo.state ||
                                                    updatedTodo.isSnoozed(nowMillis) != snoozed
                                                ) {
                                                    focusManager.clearFocus()
                                                    onClearFocus()
                                                }
                                                onUpdateTodo(updatedTodo, touchModifiedAt)
                                            },
                                            onEditText = { text -> onEditText(todo.id, text) },
                                            onDelete = {
                                                focusManager.clearFocus()
                                                onClearFocus()
                                                onDeleteTodo(todo)
                                            },
                                            onSwipeDelete = {
                                                focusManager.clearFocus()
                                                onClearFocus()
                                                onSwipeDeleteTodo(todo)
                                            },
                                            onComplete = {
                                                focusManager.clearFocus()
                                                onClearFocus()
                                                onCompleteTodo(todo)
                                            },
                                            onSnooze = {
                                                focusManager.clearFocus()
                                                onClearFocus()
                                                onRequestSnooze(todo)
                                            },
                                            onTogglePin = if (todo.state == TodoState.DONE) {
                                                null
                                            } else {
                                                {
                                                    // Only an active row drops its was-snoozed marker.
                                                    val snoozeUntil =
                                                        if (snoozed) todo.snoozeUntil else null
                                                    onUpdateTodo(
                                                        todo.copy(pinned = !todo.pinned, snoozeUntil = snoozeUntil),
                                                        true,
                                                    )
                                                }
                                            },
                                            onCreateNewTodo = onCreateTodoAbove,
                                            tagCounts = tagCounts,
                                            onTagSuggestions = { offer ->
                                                if (offer != null) {
                                                    tagSuggestions = todo.id to offer
                                                } else if (tagSuggestions?.first == todo.id) {
                                                    tagSuggestions = null
                                                }
                                            },
                                            modifier = Modifier
                                                .animateItem()
                                                .drawWithContent {
                                                    drawContent()
                                                    if (highlight > 0f) drawRect(highlightColor.copy(alpha = highlight))
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
        }
    }
}

/** Tags to offer while one is typed, and what picking one does. */
class TagSuggestions(val names: List<String>, val pick: (String) -> Unit)

/** A strip on top of the keyboard offering known tags, in place of the filter bar. */
@Composable
private fun TagBar(suggestions: TagSuggestions) {
    val hapticFeedback = LocalHapticFeedback.current
    val tagColor = MaterialTheme.colorScheme.primary
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .height(48.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            for (name in suggestions.names) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxHeight()
                        // Taking focus would close the editor being typed in.
                        .focusProperties { canFocus = false }
                        .clickable {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            suggestions.pick(name)
                        }
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        "#$name",
                        color = tagColor,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .background(tagColor.copy(alpha = TAG_CHIP_ALPHA), RoundedCornerShape(4.dp))
                            .padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}

/** A swipe background's soft and armed (past the threshold) fills, icon and label. */
private data class SwipeLook(
    val soft: Color,
    val onSoft: Color,
    val armed: Color,
    val onArmed: Color,
    val icon: ImageVector,
    val label: String,
)

@Composable
fun TodoItem(
    todo: Todo,
    shouldRequestFocus: Boolean,
    modifier: Modifier = Modifier,
    // Derived by the caller from its ticking clock.
    snoozed: Boolean = false,
    // Whether Enter in this todo with text starts another; read once as editing starts.
    continues: Boolean = false,
    onFocused: (String) -> Unit,
    onBlurred: (String) -> Unit = {},
    onUpdate: (Todo, Boolean) -> Unit,
    onDelete: () -> Unit,
    // Text typed into the editor.
    onEditText: (String) -> Unit = {},
    onSwipeDelete: () -> Unit = onDelete,
    onComplete: () -> Unit = { onUpdate(todo.copy(state = TodoState.DONE, snoozeUntil = null), true) },
    onSnooze: () -> Unit,
    // Null disables pinning (passed for every row but a done one).
    onTogglePin: (() -> Unit)? = null,
    onCreateNewTodo: () -> Unit,
    // Every tag in use, offered while one is typed.
    tagCounts: Map<String, Tags.Known> = emptyMap(),
    // Receives the tags to offer above the keyboard, or null when there are none.
    onTagSuggestions: (TagSuggestions?) -> Unit = {},
) {
    // At rest the row is a plain Text; tapping swaps in the editor (`editing` gates it).
    var editing by remember(todo.id) { mutableStateOf(false) }
    var fieldValue by remember(todo.id) { mutableStateOf(TextFieldValue(todo.text)) }
    // Tap offset into the text, or null if the tap missed it (→ caret to end).
    var caretFromTap by remember(todo.id) { mutableStateOf<Int?>(null) }
    // Where the link under the tap leads, or null off one; a tap on a link opens it, not the editor.
    var linkFromTap by remember(todo.id) { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val currentOpenLink by rememberUpdatedState<(String) -> Unit>({ href -> runCatching { uriHandler.openUri(href) } })
    var textLayoutResult by remember(todo.id) { mutableStateOf<TextLayoutResult?>(null) }
    var editorLayoutResult by remember(todo.id) { mutableStateOf<TextLayoutResult?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    var hasFocused by remember { mutableStateOf(false) }
    // Reset each time the editor opens; gates the blur handler so the field's initial unfocused callback isn't read as a blur.
    var focusedThisSession by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // rememberUpdatedState: the gesture blocks are keyed on todo.id, so they'd otherwise capture stale closures.
    val currentTodo by rememberUpdatedState(todo)
    val currentSnoozed by rememberUpdatedState(snoozed)
    val currentOnUpdate by rememberUpdatedState(onUpdate)
    val currentOnSwipeDelete by rememberUpdatedState(onSwipeDelete)
    val currentOnComplete by rememberUpdatedState(onComplete)
    val currentOnSnooze by rememberUpdatedState(onSnooze)
    val currentOnEditText by rememberUpdatedState(onEditText)
    // Long-press pin: haptic + toggle, no-op when onTogglePin is null.
    val currentOnPinLongPress by rememberUpdatedState<() -> Unit>({
        onTogglePin?.let { toggle ->
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            toggle()
        }
    })

    // Enter edit mode with the caret at [caret] (clamped).
    val enterEdit: (Int) -> Unit = { caret ->
        val full = currentTodo.text
        fieldValue = TextFieldValue(full, TextRange(caret.coerceIn(0, full.length)))
        focusedThisSession = false
        editing = true
    }

    val dismissState = rememberSwipeToDismissBoxState(
        positionalThreshold = { totalDistance -> totalDistance * 0.4f },
    )
    // The row swipe reads this inflated slop; base is restored inside the row for taps/text.
    val baseViewConfig = LocalViewConfiguration.current
    val swipeViewConfig = remember(baseViewConfig) { inflatedSlop(baseViewConfig) }
    val swipeDirection by remember { derivedStateOf { dismissState.dismissDirection } }
    val cornerMaxPx = with(LocalDensity.current) { CORNER_MAX_DP.dp.toPx() }
    val cornerRampPx = with(LocalDensity.current) { CORNER_RAMP_DP.dp.toPx() }
    val cornerRadius by remember {
        derivedStateOf {
            val offset = runCatching { dismissState.requireOffset() }.getOrDefault(0f)
            cornerMaxPx * LinearOutSlowInEasing.transform((abs(offset) / cornerRampPx).coerceAtMost(1f))
        }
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
            runCatching { focusRequester.requestFocus() }
        }
    }

    CompositionLocalProvider(LocalViewConfiguration provides swipeViewConfig) {
    SwipeToDismissBox(
        state = dismissState,
        // Consume the whole gesture in the edge strip so a row-dismiss never starts there (leaves the OS back gesture room).
        modifier = modifier.pointerInput(Unit) {
            val edgePx = EDGE_REJECT_DP.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial
                )
                val nearEdge = down.position.x < edgePx ||
                    down.position.x > size.width - edgePx
                if (nearEdge) {
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.none { it.pressed }) break
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        },
        onDismiss = { direction ->
            val done = currentTodo.state == TodoState.DONE
            when (direction) {
                SwipeToDismissBoxValue.EndToStart ->
                    if (done) currentOnSwipeDelete() else currentOnComplete()

                SwipeToDismissBoxValue.StartToEnd ->
                    if (done || currentSnoozed) {
                        currentOnUpdate(currentTodo.restored(currentSnoozed), true)
                    } else {
                        currentOnSnooze()
                    }

                else -> Unit
            }
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch { dismissState.snapTo(SwipeToDismissBoxValue.Settled) }
        },
        backgroundContent = {
            if (swipeDirection != SwipeToDismissBoxValue.Settled) {
                val colorScheme = MaterialTheme.colorScheme
                val done = todo.state == TodoState.DONE
                val startLook = if (done || snoozed) {
                    SwipeLook(
                        colorScheme.secondaryContainer, colorScheme.onSecondaryContainer,
                        colorScheme.secondary, colorScheme.onSecondary, Icons.Rounded.Restore, "Restore",
                    )
                } else {
                    SwipeLook(
                        colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer,
                        colorScheme.tertiary, colorScheme.onTertiary, Icons.Rounded.Schedule, "Snooze",
                    )
                }
                val endLook = if (done) {
                    SwipeLook(
                        colorScheme.errorContainer, colorScheme.onErrorContainer,
                        colorScheme.error, colorScheme.onError, Icons.Rounded.Delete, "Delete",
                    )
                } else {
                    SwipeLook(
                        colorScheme.primaryContainer, colorScheme.onPrimaryContainer,
                        colorScheme.primary, colorScheme.onPrimary, Icons.Rounded.Check, "Done",
                    )
                }
                val target by remember { derivedStateOf { dismissState.targetValue } }
                LaunchedEffect(target != SwipeToDismissBoxValue.Settled) {
                    if (target != SwipeToDismissBoxValue.Settled) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                }
                val startArmed = target == SwipeToDismissBoxValue.StartToEnd
                val endArmed = target == SwipeToDismissBoxValue.EndToStart
                val startFill by animateColorAsState(if (startArmed) startLook.armed else startLook.soft, label = "swipeStartFill")
                val startInk by animateColorAsState(if (startArmed) startLook.onArmed else startLook.onSoft, label = "swipeStartInk")
                val endFill by animateColorAsState(if (endArmed) endLook.armed else endLook.soft, label = "swipeEndFill")
                val endInk by animateColorAsState(if (endArmed) endLook.onArmed else endLook.onSoft, label = "swipeEndInk")
                // The two fills meet under the middle of the row, so changing direction never shows a color change.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val offset = runCatching { dismissState.requireOffset() }.getOrDefault(0f)
                            val split = (size.width / 2 + offset).coerceIn(0f, size.width)
                            drawRect(startFill, size = Size(split, size.height))
                            drawRect(endFill, topLeft = Offset(split, 0f), size = Size(size.width - split, size.height))
                        }
                        .padding(horizontal = 24.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.align(Alignment.CenterStart),
                    ) {
                        Icon(startLook.icon, contentDescription = null, tint = startInk)
                        Text(startLook.label, color = startInk, style = MaterialTheme.typography.labelLarge)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Text(endLook.label, color = endInk, style = MaterialTheme.typography.labelLarge)
                        Icon(endLook.icon, contentDescription = null, tint = endInk)
                    }
                }
            }
        },
        enableDismissFromStartToEnd = true
    ) {
        // Restore base slop inside the row so taps/long-press aren't dulled by the swipe's inflated slop.
        CompositionLocalProvider(LocalViewConfiguration provides baseViewConfig) {
        val rowColor = MaterialTheme.colorScheme.surfaceContainerLowest
        // While editing, the text is plain, so its links have no actions.
        val linkActions = remember(todo.text, editing) {
            val hrefs = if (editing) emptyList() else findWebLinks(todo.text).map { it.href }.distinct()
            hrefs.map { href ->
                val name = if (hrefs.size > 1) " ${href.removePrefix("https://").removePrefix("http://")}" else ""
                CustomAccessibilityAction("Open link$name") { currentOpenLink(href); true }
            }
        }
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .drawBehind {
                    drawRoundRect(rowColor, cornerRadius = CornerRadius(cornerRadius, cornerRadius))
                }
                .semantics {
                    val done = todo.state == TodoState.DONE
                    val restore = CustomAccessibilityAction("Restore") {
                        currentOnUpdate(currentTodo.restored(currentSnoozed), true)
                        true
                    }
                    val rowActions = if (done) {
                        listOf(restore, CustomAccessibilityAction("Delete") { currentOnSwipeDelete(); true })
                    } else {
                        listOf(
                            CustomAccessibilityAction("Complete") { currentOnComplete(); true },
                            if (snoozed) restore else CustomAccessibilityAction("Snooze") { currentOnSnooze(); true },
                        )
                    }
                    customActions = rowActions + linkActions
                }
                // combinedClickable (not detectTapGestures) so taps arbitrate with the swipe/scroll parents.
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        val link = linkFromTap
                        if (!editing) {
                            if (link != null) currentOpenLink(link) else enterEdit(caretFromTap ?: currentTodo.text.length)
                        }
                        caretFromTap = null
                        linkFromTap = null
                    },
                    onLongClick = {
                        currentOnPinLongPress()
                        caretFromTap = null
                        linkFromTap = null
                    },
                )
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            val colorScheme = MaterialTheme.colorScheme
            // Pinned displaces the state dot only on an active row; elsewhere it just
            // tints it. A done row is already primary, so it needs no branch.
            val showsPin = todo.pinned && todo.state != TodoState.DONE && !snoozed
            val (stateIcon, stateIconTint) = when {
                todo.state == TodoState.DONE -> Icons.Rounded.CheckCircle to colorScheme.primary
                snoozed -> Icons.Rounded.Schedule to
                    if (todo.pinned) colorScheme.primary else colorScheme.tertiary

                showsPin -> Icons.Outlined.PushPin to colorScheme.primary
                todo.snoozeUntil != null -> Icons.Outlined.Schedule to colorScheme.tertiary  // Was snoozed, now active
                else -> Icons.Rounded.RadioButtonUnchecked to colorScheme.onSurfaceVariant
            }
            // Shared by the display Text and editor so entering edit doesn't shift the text.
            val editorTextStyle = MaterialTheme.typography.bodyLarge.copy(
                color = if (todo.state == TodoState.DONE) colorScheme.onSurfaceVariant
                else colorScheme.onSurface,
                textDecoration = if (todo.state == TodoState.DONE)
                    TextDecoration.LineThrough else TextDecoration.None,
            )
            val placeholderTextStyle = MaterialTheme.typography.bodyLarge.copy(
                color = colorScheme.onSurfaceVariant,
            )
            val tagColor = colorScheme.primary
            val inlineStyle = remember(editorTextStyle.color, tagColor) {
                InlineStyleTransformation(editorTextStyle.color, tagColor)
            }
            Icon(
                imageVector = stateIcon,
                contentDescription = if (todo.pinned) "Pinned" else null,
                tint = stateIconTint,
                // Centers the 22dp icon on the 24sp first line of text.
                modifier = Modifier
                    .padding(top = 1.dp, end = 16.dp)
                    .size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                if (editing) {
                    // Fixed for the whole edit: changing it restarts the keyboard's input mid-word.
                    val imeAction = remember { if (continues) ImeAction.Next else ImeAction.Done }
                    val applyEdit: (TextFieldValue) -> Unit = { newValue ->
                        if (!newValue.text.contains('\n')) {
                            fieldValue = newValue
                            currentOnEditText(newValue.text)
                        }
                    }
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = applyEdit,
                        onTextLayout = { editorLayoutResult = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tagChips(fieldValue.text, { editorLayoutResult }, tagColor)
                            .focusRequester(focusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasFocused = true
                                    focusedThisSession = true
                                    onFocused(todo.id)
                                } else if (focusedThisSession) {
                                    editing = false
                                    onBlurred(todo.id)
                                }
                            },
                        textStyle = editorTextStyle,
                        visualTransformation = inlineStyle,
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = imeAction),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                if (fieldValue.text.isNotBlank()) {
                                    onCreateNewTodo()
                                } else {
                                    focusManager.clearFocus()
                                }
                            },
                            onDone = {
                                focusManager.clearFocus()
                            }
                        ),
                        decorationBox = { innerTextField ->
                            if (fieldValue.text.isEmpty()) {
                                Text(text = "Enter todo...", style = placeholderTextStyle)
                            }
                            innerTextField()
                        }
                    )
                    val selection = fieldValue.selection
                    val typedTag = if (selection.collapsed) Tags.typing(fieldValue.text, selection.start) else null
                    val suggestedTags = if (typedTag == null) {
                        emptyList()
                    } else {
                        Tags.suggest(tagCounts, todo.text, typedTag.prefix)
                    }
                    val currentField by rememberUpdatedState(fieldValue)
                    val currentApplyEdit by rememberUpdatedState(applyEdit)
                    DisposableEffect(suggestedTags) {
                        onTagSuggestions(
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
                            }
                        )
                        onDispose { onTagSuggestions(null) }
                    }
                } else {
                    // Passively record the tap's caret offset (Initial pass, no consume) so onClick opens there.
                    Text(
                        text = if (todo.text.isEmpty()) AnnotatedString("Enter todo...")
                        else remember(todo.text, editorTextStyle.color, tagColor) {
                            styledTodoText(todo.text, editorTextStyle.color, tagColor, linkColor = tagColor)
                        },
                        style = if (todo.text.isEmpty()) placeholderTextStyle else editorTextStyle,
                        onTextLayout = { textLayoutResult = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tagChips(todo.text, { textLayoutResult }, tagColor)
                            .pointerInput(todo.id) {
                                // Passive Initial-pass observer: never reads isConsumed (the parent
                                // clickable consumes the down, which would falsely read as cancel),
                                // only drops the caret if the gesture turns into a drag (slop exceeded).
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    caretFromTap =
                                        textLayoutResult?.getOffsetForPosition(down.position)
                                    linkFromTap = textLayoutResult?.let { webLinkAt(it, down.position) }
                                    val slop = viewConfiguration.touchSlop
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change =
                                            event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if ((change.position - down.position).getDistance() > slop) {
                                            caretFromTap = null
                                            linkFromTap = null
                                            break
                                        }
                                    }
                                }
                            }
                    )
                }
                if (todo.snoozeUntil != null) {
                    val snoozeMillis = LocalDateTimeUtil.toEpochMillis(todo.snoozeUntil)
                    // Re-key on the 24h boundary (where formatSnoozeTime's format flips) so an aged row re-formats; still memoized for scroll.
                    val within24h =
                        abs(snoozeMillis - System.currentTimeMillis()) < DAY_MILLIS
                    val snoozeLabel = remember(snoozeMillis, within24h, snoozed) {
                        val time = LocalDateTimeUtil.formatSnoozeTime(snoozeMillis)
                        if (snoozed) time else "Unsnoozed · $time"
                    }
                    Text(
                        text = snoozeLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (snoozed) colorScheme.tertiary else colorScheme.onSurfaceVariant
                    )
                }
                val repeat = todo.repeat
                if (repeat != null && todo.state != TodoState.DONE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = remember(repeat) { repeat.text() },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        }
    }
    }
}

@Preview(showBackground = true)
@Composable
private fun TodoScreenEmptyPreview() {
    LatrTheme(dynamicColor = false) {
        TodoScreenContent(
            todos = emptyList(),
            onCreateTodo = {},
            onUpdateTodo = { _, _ -> },
            onDeleteTodo = {},
            onTodoFocused = {},
            onRequestSnooze = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TodoScreenWithItemsPreview() {
    LatrTheme(dynamicColor = false) {
        TodoScreenContent(
            todos = listOf(
                Todo(id = "1", text = "Buy groceries", pinned = true),
                Todo(id = "2", text = "Walk the dog", snoozeUntil = "2024-01-15T10:00:00"),
                Todo(id = "3", text = "Finish project report")
            ),
            onCreateTodo = {},
            onUpdateTodo = { _, _ -> },
            onDeleteTodo = {},
            onTodoFocused = {},
            onRequestSnooze = {},
            undoVisible = true,
            undoLabel = "Completed",
        )
    }
}

@Preview(showBackground = true, name = "Toolbar")
@Composable
private fun FilterToolbarPreview() {
    LatrTheme(dynamicColor = false) {
        FilterToolbar(selected = StatusFilter.ACTIVE, onSelect = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun TodoItemPreview() {
    LatrTheme(dynamicColor = false) {
        TodoItem(
            todo = Todo(id = "1", text = "Sample todo item"),
            shouldRequestFocus = false,
            onFocused = {},
            onUpdate = { _, _ -> },
            onDelete = {},
            onSnooze = {},
            onCreateNewTodo = {}
        )
    }
}

@Preview(showBackground = true, name = "Todo - Done")
@Composable
private fun TodoItemDonePreview() {
    LatrTheme(dynamicColor = false) {
        TodoItem(
            todo = Todo(id = "1", text = "Completed task", state = TodoState.DONE),
            shouldRequestFocus = false,
            onFocused = {},
            onUpdate = { _, _ -> },
            onDelete = {},
            onSnooze = {},
            onCreateNewTodo = {}
        )
    }
}

@Preview(showBackground = true, name = "Todo - Snoozed")
@Composable
private fun TodoItemSnoozedPreview() {
    LatrTheme(dynamicColor = false) {
        TodoItem(
            todo = Todo(
                id = "1",
                text = "Snoozed task",
                snoozeUntil = LocalDateTimeUtil.fromEpochMillis(
                    System.currentTimeMillis() + 2 * 60 * 60 * 1000
                )
            ),
            shouldRequestFocus = false,
            snoozed = true,
            onFocused = {},
            onUpdate = { _, _ -> },
            onDelete = {},
            onSnooze = {},
            onCreateNewTodo = {}
        )
    }
}

@Preview(showBackground = true, name = "Todo - Was Snoozed (now active)")
@Composable
private fun TodoItemWasSnoozedPreview() {
    LatrTheme(dynamicColor = false) {
        TodoItem(
            todo = Todo(
                id = "1",
                text = "Unsnoozed task",
                state = TodoState.ACTIVE,
                snoozeUntil = LocalDateTimeUtil.fromEpochMillis(
                    System.currentTimeMillis() - 60 * 60 * 1000
                )
            ),
            shouldRequestFocus = false,
            onFocused = {},
            onUpdate = { _, _ -> },
            onDelete = {},
            onSnooze = {},
            onCreateNewTodo = {}
        )
    }
}

@Preview(showBackground = true, name = "Screen - Snoozed Filter")
@Composable
private fun TodoScreenSnoozedPreview() {
    LatrTheme(dynamicColor = false) {
        TodoScreenContent(
            todos = listOf(
                Todo(id = "1", text = "Call mom", snoozeUntil = "2030-01-20T09:00:00"),
                Todo(id = "2", text = "Review PR", snoozeUntil = "2030-01-16T14:00:00"),
            ),
            onCreateTodo = {},
            onUpdateTodo = { _, _ -> },
            onDeleteTodo = {},
            onTodoFocused = {},
            onRequestSnooze = {},
            initialStatusFilter = StatusFilter.SNOOZED
        )
    }
}

@Preview(showBackground = true, name = "Screen - Done Filter")
@Composable
private fun TodoScreenDonePreview() {
    LatrTheme(dynamicColor = false) {
        TodoScreenContent(
            todos = listOf(
                Todo(id = "1", text = "Buy groceries", state = TodoState.DONE),
                Todo(id = "2", text = "Send email", state = TodoState.DONE),
            ),
            onCreateTodo = {},
            onUpdateTodo = { _, _ -> },
            onDeleteTodo = {},
            onTodoFocused = {},
            onRequestSnooze = {},
            onClearAllDone = {},
            initialStatusFilter = StatusFilter.DONE
        )
    }
}
