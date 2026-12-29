package cc.hafa.latr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.ui.theme.paper
import cc.hafa.latr.util.CornerSide
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Tags
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// How long after a todo's edit starts it is kept in view even when off screen.
private const val FOLLOW_MS = 1_500L

// How long a reminder's tap waits for its todo to show up in the list, and how long it stays lit.
private const val OPEN_WAIT_MS = 5_000L
private const val HIGHLIGHT_MS = 1_500L

// The floating buttons and bars fade and slide over this long.
private const val BUTTONS_MS = 200

// How far (px) a scroll must move to tuck the floating buttons away or bring them back.
private const val BUTTONS_SCROLL_SLOP = 2f

// The corner button keeps this far from the sides, and this far above the view bar.
private val CORNER_GAP = 16.dp
private val CORNER_ABOVE_BAR = 12.dp
private val CORNER_BOTTOM = VIEW_BAR_GAP + VIEW_BAR_HEIGHT + CORNER_ABOVE_BAR

// The undo bar sits centered on the corner button's line, clear of it, or above the search field.
private val UNDO_BAR_HEIGHT = 48.dp
private val UNDO_OVER_BAR = CORNER_BOTTOM + (CORNER_BUTTON - UNDO_BAR_HEIGHT) / 2
private val UNDO_OVER_SEARCH = 72.dp
private val UNDO_END_GAP = 84.dp
private val UNDO_SIDE_GAP = 16.dp

// The end of a list scrolls clear of the view bar and the corner button; while a todo is edited, of the tag bar.
private val LIST_END_CLEAR = CORNER_BOTTOM + CORNER_BUTTON + CORNER_GAP
private val EDIT_END_CLEAR = 56.dp
private val SEARCH_END_CLEAR = 8.dp

// How far the page's color fades in above the view bar, and where it turns solid.
private val BAR_FADE = 24.dp
private const val BAR_FADE_SOLID = 0.4f

// The keys of the large title and of the empty list's text.
private const val TITLE_KEY = "title"
private const val STATUS_KEY = "status"

/** The lists a reminder's todo is looked for in, first match opened. */
private val OPEN_ORDER = listOf(StatusFilter.ACTIVE, StatusFilter.SNOOZED, StatusFilter.DONE)

// How many items come before a list's first: the large title.
private const val ITEMS_BEFORE = 1

/**
 * The lists of todos as inbox draws them: Active, Snoozed and Done in a pager, each under its large
 * title, edge to edge on the page's color, with tag bundles in Active; the floating bar of lists at the bottom (a
 * swipe along it pages), a round button for a new todo, the undo bar, and search at the bottom
 * over every todo. [todos] is null before the first snapshot (a spinner shows).
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TodoScreenContent(
    todos: List<Todo>?,
    modifier: Modifier = Modifier,
    focusId: String? = null,
    composingId: String? = null,
    onCreateTodo: () -> Unit = {},
    onCreateTodoAbove: () -> Unit = onCreateTodo,
    onRestoreTodo: (Todo) -> Unit = {},
    onTogglePin: (Todo) -> Unit = {},
    onEditText: (String, String) -> Unit = { _, _ -> },
    onDeleteTodo: (Todo) -> Unit = {},
    onCompleteTodos: (List<Todo>) -> Unit = {},
    onPinTodos: (List<Todo>) -> Unit = {},
    onTodoFocused: (String) -> Unit = {},
    onTodoBlurred: (String) -> Unit = {},
    onClearFocus: () -> Unit = {},
    onRequestSnooze: (List<Todo>, String) -> Unit = { _, _ -> },
    onClearAllDone: (() -> Unit)? = null,
    onUndo: () -> Unit = {},
    undoVisible: Boolean = false,
    undoLabel: String = "",
    onFilterChangeStarted: () -> Unit = {},
    onFilterChanged: () -> Unit = {},
    onMore: () -> Unit = {},
    cornerSide: CornerSide = CornerSide.RIGHT,
    onCornerSide: (CornerSide) -> Unit = {},
    openTodoId: String? = null,
    onTodoOpened: (String) -> Unit = {},
) {
    // Nothing writes to a todo when its snooze lapses, so this has to advance itself.
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val tagUses = remember(todos) { Tags.uses(todos.orEmpty().map { it.text to it.modifiedAt }) }
    val currentTagUses by rememberUpdatedState(tagUses)
    val tagUsesNow = remember { { currentTagUses } }
    // Keyed by the todo offering them, so a row closing can't clear the next row's.
    var tagSuggestions by remember { mutableStateOf<Pair<String, TagSuggestions>?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchBarHeight by remember { mutableIntStateOf(0) }
    var openBundle by rememberSaveable { mutableStateOf<String?>(null) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var savedPage by rememberSaveable { mutableIntStateOf(DEFAULT_TAB) }
    val pagerState = rememberPagerState(initialPage = savedPage) { TAB_ORDER.size }
    val statusFilter = TAB_ORDER[pagerState.settledPage]
    val cacheWindow = remember { LazyLayoutCacheWindow(ahead = 300.dp, behind = 150.dp) }
    val listStates = TAB_ORDER.map { rememberLazyListState() }
    val searchListState = rememberLazyListState()
    // The lists shown before, which Back returns through.
    val history = remember { mutableStateListOf<Int>() }
    var goingBack by remember { mutableStateOf(false) }

    val heldPlace = remember { HeldPlace() }
    val placedTodos = remember(todos, focusId) { heldPlace.place(todos.orEmpty(), focusId) }
    val liveById = remember(todos) { todos.orEmpty().associateBy { it.id } }
    // Grouped on the held todos and drawn with the live ones, so an edit doesn't move its row, in or out of a bundle.
    val groupsByFilter = remember(placedTodos, liveById, nowMillis) {
        TAB_ORDER.associateWith { filter ->
            groupForFilter(placedTodos.filterAndSort(filter, "", nowMillis), filter, nowMillis).map { group ->
                group.withTodos { liveById[it.id] ?: it }
            }
        }
    }
    val itemsByFilter = remember(groupsByFilter, openBundle, showAll) {
        TAB_ORDER.associateWith { filter ->
            val groups = groupsByFilter[filter].orEmpty()
            val active = filter == StatusFilter.ACTIVE
            listItems(groups, if (active) openBundle else null, showAll, doneAll = active)
        }
    }
    val searchItems = remember(searchOpen, placedTodos, liveById, searchQuery, nowMillis) {
        if (searchOpen) {
            val found = placedTodos.filterAndSort(null, searchQuery, nowMillis).map { liveById[it.id] ?: it }
            listItems(listOf(TodoGroup("search", "", found.map { GroupEntry.Single(it) })), null, showAll = true, headed = false)
        } else {
            emptyList()
        }
    }
    val shownItems = if (searchOpen) searchItems else itemsByFilter[statusFilter].orEmpty()
    val shownListState = if (searchOpen) searchListState else listStates[pagerState.settledPage]

    LaunchedEffect(pagerState.settledPage) { savedPage = pagerState.settledPage }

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

    val currentOnClearFocus by rememberUpdatedState(onClearFocus)
    val endEdit: () -> Unit = remember(focusManager) {
        {
            focusManager.clearFocus()
            currentOnClearFocus()
        }
    }

    // A filter change drops older undos but keeps one armed by the edit it ends (a todo left blank).
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.drop(1).collect { onFilterChangeStarted() }
    }
    var previousPage by remember { mutableStateOf<Int?>(null) }
    // The page New todo is going to, whose arrival keeps the new todo's edit.
    var newTodoPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pagerState.settledPage) {
        val before = previousPage
        if (before != null && before != pagerState.settledPage) {
            if (!goingBack) {
                history.remove(before)
                history.add(before)
            }
            onFilterChanged()
            if (newTodoPage != pagerState.settledPage) endEdit()
            openBundle = null
            showAll = false
        }
        newTodoPage = null
        goingBack = false
        previousPage = pagerState.settledPage
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { endEdit() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nowMillis = System.currentTimeMillis() }

    // Back ends an edit, then closes the open bundle, then search, then goes back through the lists shown.
    BackHandler(enabled = focusId == null && !searchOpen && openBundle == null && history.isNotEmpty()) {
        val page = history.removeAt(history.lastIndex)
        goingBack = true
        scope.launch { pagerState.animateScrollToPage(page) }
    }
    BackHandler(enabled = focusId == null && openBundle == null && searchOpen) {
        searchQuery = ""
        searchOpen = false
    }
    BackHandler(enabled = focusId == null && openBundle != null) { openBundle = null }
    BackHandler(enabled = focusId != null) { endEdit() }

    // Clear focus when the keyboard is dismissed (e.g. swipe down).
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (!imeVisible && focusId != null) endEdit()
    }

    // The open bundle closes when it goes, or when a todo outside it is edited.
    val activeGroups = groupsByFilter[StatusFilter.ACTIVE].orEmpty()
    LaunchedEffect(activeGroups, openBundle) {
        if (openBundle != null && openBundleIn(activeGroups, openBundle) == null) openBundle = null
    }
    LaunchedEffect(focusId) {
        val bundle = openBundleIn(activeGroups, openBundle)
        if (focusId != null && bundle != null && bundle.todos.none { it.id == focusId }) openBundle = null
    }

    // Scroll to the focused todo and keep it in view as the keyboard comes and the row grows. For a
    // moment after the edit starts it is brought back even from off screen, unless the user scrolls.
    val userScrolls = remember { UserScrolls() }
    val currentItems by rememberUpdatedState(shownItems)
    val currentOpenBundle by rememberUpdatedState(openBundle)
    LaunchedEffect(focusId, pagerState.settledPage, searchOpen) {
        if (focusId != null) {
            val listState = shownListState
            var following = true
            userScrolls.scrolled = false
            launch {
                delay(FOLLOW_MS.milliseconds)
                following = false
            }
            snapshotFlow {
                val index = currentItems.indexOfTodo(focusId).let { if (it < 0) -1 else it + ITEMS_BEFORE }
                val layout = listState.layoutInfo
                EditedPlace(
                    index = index,
                    size = layout.visibleItemsInfo.firstOrNull { it.index == index }?.size,
                    end = layout.viewportEndOffset - layout.afterContentPadding,
                    scrolling = listState.isScrollInProgress,
                )
            }
                .filter { place -> place.index >= 0 && !place.scrolling && (place.size != null || (following && !userScrolls.scrolled)) }
                .distinctUntilChanged()
                .collect { place -> listState.reveal(place.index, currentOpenBundle?.let(::bundleKey)) }
        }
    }

    // Wait for the todo to load, then open the first list holding it (and its bundle), scroll to it and light it up.
    var highlightedId by remember { mutableStateOf<String?>(null) }
    val currentTodos by rememberUpdatedState(todos)
    val currentItemsByFilter by rememberUpdatedState(itemsByFilter)
    val currentGroupsByFilter by rememberUpdatedState(groupsByFilter)
    LaunchedEffect(openTodoId) {
        val todoId = openTodoId ?: return@LaunchedEffect
        val loaded = withTimeoutOrNull(OPEN_WAIT_MS.milliseconds) {
            snapshotFlow { currentTodos }.first { list -> list?.any { it.id == todoId } == true }
        }
        val todo = loaded?.firstOrNull { it.id == todoId }
        if (todo != null) {
            endEdit()
            searchQuery = ""
            searchOpen = false
            nowMillis = System.currentTimeMillis()
            withFrameNanos { }
            val filter = OPEN_ORDER.firstOrNull { currentItemsByFilter[it].orEmpty().holds(todo) }
            if (filter != null) {
                val page = TAB_ORDER.indexOf(filter)
                pagerState.scrollToPage(page)
                // The page change closes any open bundle, so open it only once that is done.
                snapshotFlow { previousPage }.first { it == page }
                bundleHolding(currentGroupsByFilter[filter].orEmpty(), todoId)?.let { bundle ->
                    openBundle = bundle.key
                    showAll = true
                    withFrameNanos { }
                }
                val index = currentItemsByFilter[filter].orEmpty().indexOfTodo(todoId)
                if (index >= 0) listStates[page].animateScrollToItem(index + ITEMS_BEFORE)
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

    // A scroll down tucks the floating buttons away, a scroll up brings them back, as does another list.
    var buttonsTucked by remember { mutableStateOf(false) }
    val cornerShown = remember { { !buttonsTucked && !searchOpen } }
    LaunchedEffect(pagerState.settledPage, searchOpen) { buttonsTucked = false }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { buttonsTucked = false }
    val buttonsScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -BUTTONS_SCROLL_SLOP) {
                    buttonsTucked = true
                } else if (consumed.y > BUTTONS_SCROLL_SLOP) {
                    buttonsTucked = false
                }
                return Offset.Zero
            }
        }
    }

    val currentOnTodoFocused by rememberUpdatedState(onTodoFocused)
    val currentOnTodoBlurred by rememberUpdatedState(onTodoBlurred)
    val currentOnEditText by rememberUpdatedState(onEditText)
    val currentOnCompleteTodos by rememberUpdatedState(onCompleteTodos)
    val currentOnRestoreTodo by rememberUpdatedState(onRestoreTodo)
    val currentOnTogglePin by rememberUpdatedState(onTogglePin)
    val currentOnRequestSnooze by rememberUpdatedState(onRequestSnooze)
    val currentOnDeleteTodo by rememberUpdatedState(onDeleteTodo)
    val currentOnPinTodos by rememberUpdatedState(onPinTodos)
    val currentOnCreateTodoAbove by rememberUpdatedState(onCreateTodoAbove)
    val todoActions = remember(endEdit) {
        TodoRowActions(
            focused = { id -> currentOnTodoFocused(id) },
            blurred = { id -> currentOnTodoBlurred(id) },
            editText = { id, text -> currentOnEditText(id, text) },
            complete = { todo ->
                endEdit()
                currentOnCompleteTodos(listOf(todo))
            },
            restore = { todo ->
                endEdit()
                currentOnRestoreTodo(todo)
            },
            snooze = { todo ->
                endEdit()
                currentOnRequestSnooze(listOf(todo), todo.text)
            },
            delete = { todo ->
                endEdit()
                currentOnDeleteTodo(todo)
            },
            togglePin = { todo ->
                endEdit()
                currentOnTogglePin(todo)
            },
            createAbove = { currentOnCreateTodoAbove() },
            tagSuggestions = { id, offer ->
                if (offer != null) {
                    tagSuggestions = id to offer
                } else if (tagSuggestions?.first == id) {
                    tagSuggestions = null
                }
            },
        )
    }
    val bundleActions = remember(endEdit) {
        BundleActions(
            toggle = { key ->
                endEdit()
                showAll = false
                openBundle = if (openBundle == key) null else key
            },
            doneAll = { list ->
                endEdit()
                currentOnCompleteTodos(list)
            },
            snoozeAll = { list, name ->
                endEdit()
                currentOnRequestSnooze(list, "#$name · ${list.size} todos")
            },
            pinAll = { list ->
                endEdit()
                currentOnPinTodos(list)
            },
        )
    }
    val closeBundle = remember(endEdit) {
        {
            endEdit()
            openBundle = null
        }
    }
    val showAllTodos = remember { { showAll = true } }
    val currentOnCreateTodo by rememberUpdatedState(onCreateTodo)
    val newTodo = remember(haptics, scope) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            searchQuery = ""
            searchOpen = false
            openBundle = null
            showAll = false
            // Paging there would otherwise end the new todo's edit as it arrives.
            if (pagerState.settledPage != DEFAULT_TAB) newTodoPage = DEFAULT_TAB
            scope.launch { pagerState.animateScrollToPage(DEFAULT_TAB) }
            currentOnCreateTodo()
        }
    }
    val editing = focusId != null
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    @Composable
    fun TodoList(items: List<ListItem>, listState: LazyListState, filter: StatusFilter?) {
        val frame = RowFrame(
            nowMillis = nowMillis,
            focusId = focusId,
            highlightedId = highlightedId,
            composingId = composingId,
            dim = Dim(dimmed = filter == StatusFilter.ACTIVE && openBundle != null, close = closeBundle),
            tagUses = tagUsesNow,
            todoActions = todoActions,
            bundleActions = bundleActions,
            showAll = showAllTodos,
        )
        val endClear = when {
            filter == null -> SEARCH_END_CLEAR
            editing -> EDIT_END_CLEAR
            else -> navBottom + LIST_END_CLEAR
        }
        val title = filter?.title() ?: "Search"
        val count = if (todos == null) null else items.sumOf { it.todoCount() }
        LazyColumn(
            state = listState,
            cacheWindow = cacheWindow,
            contentPadding = PaddingValues(bottom = endClear),
            modifier = Modifier
                .fillMaxSize()
                .then(if (editing && filter != null) Modifier.imePadding() else Modifier)
                .then(if (editing) Modifier.userScrolls(userScrolls, listState, scope) else Modifier),
        ) {
            item(key = TITLE_KEY, contentType = TITLE_KEY) {
                LargeTitle(title, count) {
                    if (filter == StatusFilter.DONE && items.isNotEmpty() && onClearAllDone != null) {
                        TextButton(onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            endEdit()
                            onClearAllDone()
                        }) { Text("Clear all", color = paper.accent) }
                    }
                }
            }
            if (items.isEmpty()) {
                item(key = STATUS_KEY, contentType = STATUS_KEY) { ListStatus(todos == null, filter) }
            }
            listRows(items, frame, listState)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(paper.page)
            .nestedScroll(buttonsScroll),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .weight(1f)
                    .statusBarsPadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { endEdit() },
            ) {
                if (searchOpen) {
                    TodoList(searchItems, searchListState, null)
                } else {
                    HorizontalPager(state = pagerState, userScrollEnabled = false, modifier = Modifier.fillMaxSize()) { page ->
                        RefreshBox(onRefresh = { nowMillis = System.currentTimeMillis() }) {
                            TodoList(itemsByFilter[TAB_ORDER[page]].orEmpty(), listStates[page], TAB_ORDER[page])
                        }
                    }
                }
            }
            // Search sits at the bottom, over the keyboard, in the view bar's place.
            AnimatedVisibility(
                visible = searchOpen,
                enter = fadeIn(tween(BUTTONS_MS)) + expandVertically(tween(BUTTONS_MS)),
                exit = fadeOut(tween(BUTTONS_MS)) + shrinkVertically(tween(BUTTONS_MS)),
            ) {
                SearchBar(
                    query = searchQuery,
                    onQuery = { searchQuery = it },
                    onClose = {
                        searchQuery = ""
                        searchOpen = false
                    },
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .onSizeChanged { searchBarHeight = it.height },
                )
            }
        }
        // The page's color fades in behind the view bar, so rows scrolling under it don't crowd it.
        AnimatedVisibility(
            visible = !searchOpen,
            enter = fadeIn(tween(BUTTONS_MS)),
            exit = fadeOut(tween(BUTTONS_MS)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val pageColor = paper.page
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to pageColor.copy(alpha = 0f), BAR_FADE_SOLID to pageColor))
                    .navigationBarsPadding()
                    .padding(top = BAR_FADE, bottom = VIEW_BAR_GAP),
            ) {
                // A swipe along the bar pages between the lists; it must be clearly sideways to start.
                val baseSlop = LocalViewConfiguration.current
                val barSlop = remember(baseSlop) { inflatedSlop(baseSlop) }
                CompositionLocalProvider(LocalViewConfiguration provides barSlop) {
                    ViewBar(
                        current = TAB_ORDER[pagerState.targetPage],
                        onPick = { filter -> scope.launch { pagerState.animateScrollToPage(TAB_ORDER.indexOf(filter)) } },
                        onTop = { scope.launch { listStates[pagerState.settledPage].animateScrollToItem(0) } },
                        onMore = {
                            endEdit()
                            onMore()
                        },
                        onSearch = {
                            openBundle = null
                            searchOpen = true
                        },
                        tabsModifier = Modifier.pageSwipe(pagerState, scope),
                    )
                }
            }
        }
        UndoSlot(
            visible = undoVisible,
            label = undoLabel,
            onUndo = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onUndo()
            },
            cornerShown = cornerShown,
            overSearch = searchOpen,
        )
        CornerSlot(shown = cornerShown, side = cornerSide, onSide = onCornerSide, onTap = newTodo)
        val offeredTags = tagSuggestions?.second
        if (offeredTags != null && imeVisible) {
            // Over the keyboard, and over the search field while it is open.
            val aboveSearch = if (searchOpen) with(LocalDensity.current) { searchBarHeight.toDp() } else 0.dp
            TagBar(offeredTags, Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = aboveSearch))
        }
    }
}

/** The undo bar: centered on the corner button's line and clear of it while [cornerShown], or above the search field. */
@Composable
private fun BoxScope.UndoSlot(visible: Boolean, label: String, onUndo: () -> Unit, cornerShown: () -> Boolean, overSearch: Boolean) {
    // Read here, so a scroll tucking the corner button away recomposes only this.
    val sideGap = if (cornerShown()) UNDO_END_GAP else UNDO_SIDE_GAP
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .imePadding()
            .padding(start = sideGap, end = sideGap, bottom = if (overSearch) UNDO_OVER_SEARCH else UNDO_OVER_BAR),
    ) {
        UndoBar(label = label, onUndo = onUndo)
    }
}

/** The round New todo button in its bottom corner, while [shown]. */
@Composable
private fun BoxScope.CornerSlot(shown: () -> Boolean, side: CornerSide, onSide: (CornerSide) -> Unit, onTap: () -> Unit) {
    AnimatedVisibility(
        visible = shown(),
        enter = slideInVertically(tween(BUTTONS_MS)) { it / 2 } + fadeIn(tween(BUTTONS_MS)),
        exit = slideOutVertically(tween(BUTTONS_MS)) { it / 2 } + fadeOut(tween(BUTTONS_MS)),
        modifier = Modifier
            .align(cornerAlignment(side))
            .navigationBarsPadding()
            .padding(start = CORNER_GAP, end = CORNER_GAP, bottom = CORNER_BOTTOM),
    ) {
        CornerButton(label = "New todo", icon = Icons.Outlined.Add, side = side, onSide = onSide, onTap = onTap)
    }
}

// How many todos an item shows the list holding: a row one, a bundle all of its own (an open bundle's rows are counted with it).
private fun ListItem.todoCount(): Int = when (this) {
    is ListItem.Row -> if (raised) 0 else 1
    is ListItem.Bundle -> bundle.todos.size
    else -> 0
}

/** Pull to refresh the clock, with inbox's indicator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshBox(onRefresh: () -> Unit, content: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val state = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) {
        var armed = false
        snapshotFlow { state.distanceFraction >= 1f }.collect { atThreshold ->
            if (atThreshold && !armed) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            armed = atThreshold
        }
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            scope.launch {
                refreshing = true
                onRefresh()
                delay(500.milliseconds)
                refreshing = false
            }
        },
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refreshing,
                containerColor = paper.container,
                color = paper.accent,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { content() }
}

/** An empty list's text, or a spinner while the todos load. */
@Composable
private fun ListStatus(loading: Boolean, filter: StatusFilter?) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(top = 64.dp, start = 24.dp, end = 24.dp)) {
        if (loading) {
            CircularProgressIndicator(color = paper.accent)
        } else {
            val (title, hint) = when (filter) {
                StatusFilter.ACTIVE -> "Nothing to do." to "Tap + to add a todo."
                StatusFilter.SNOOZED -> "Nothing snoozed." to "Swipe a todo right to snooze it."
                StatusFilter.DONE -> "Nothing done yet." to "Swipe a todo left to mark it done."
                null -> "No todos match that search." to "Try fewer words."
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = paper.text, textAlign = TextAlign.Center)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = paper.textSecondary, textAlign = TextAlign.Center)
            }
        }
    }
}
