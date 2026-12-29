package cc.hafa.latr.ui

// The bottom bar of lists and the large title, ported from inbox's android ui/ViewBar.kt.

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.hafa.latr.ui.theme.paper

/** The view bar's height, and its round search button's size. */
internal val VIEW_BAR_HEIGHT = 60.dp

/** How far the view bar keeps from the bottom of the screen (above the navigation bar) and from its sides. */
internal val VIEW_BAR_GAP = 16.dp

// The soft shadow under the bar and its search button.
private val BAR_SHADOW = 8.dp

private val TAB_SHAPE = RoundedCornerShape(26.dp)

/** A list's name, as its tab and its title say it. */
internal fun StatusFilter.title(): String = when (this) {
    StatusFilter.ACTIVE -> "Active"
    StatusFilter.SNOOZED -> "Snoozed"
    StatusFilter.DONE -> "Done"
}

/** A list's icon on its tab. */
internal fun StatusFilter.icon(): ImageVector = when (this) {
    StatusFilter.ACTIVE -> Icons.Outlined.Inbox
    StatusFilter.SNOOZED -> Icons.Outlined.Schedule
    StatusFilter.DONE -> Icons.Outlined.Check
}

/**
 * The floating bar at the bottom of the lists: a tab for each of [TAB_ORDER], then More, and a round
 * search button beside it. A tap on another tab runs [onPick] with its list, on the [current] one
 * [onTop]; More runs [onMore]; the search button runs [onSearch]. [tabsModifier] goes on the tabs'
 * pill (latr pages between lists by a swipe along it).
 */
@Composable
internal fun ViewBar(
    current: StatusFilter,
    onPick: (StatusFilter) -> Unit,
    onTop: () -> Unit,
    onMore: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    tabsModifier: Modifier = Modifier,
) {
    val colors = paper
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = VIEW_BAR_GAP).focusProperties { canFocus = false },
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(VIEW_BAR_HEIGHT)
                .shadow(BAR_SHADOW, CircleShape)
                .background(colors.container, CircleShape)
                .border(1.dp, colors.separator, CircleShape)
                .then(tabsModifier)
                .padding(4.dp)
                .selectableGroup(),
        ) {
            for (filter in TAB_ORDER) {
                val selected = filter == current
                BarTab(
                    name = filter.title(),
                    icon = filter.icon(),
                    selected = selected,
                    modifier = Modifier.selectable(selected = selected, role = Role.Tab) { if (selected) onTop() else onPick(filter) },
                )
            }
            BarTab(
                name = "More",
                icon = Icons.Outlined.MoreHoriz,
                selected = false,
                modifier = Modifier.clickable(role = Role.Tab, onClickLabel = "Open account and more", onClick = onMore),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(VIEW_BAR_HEIGHT)
                .shadow(BAR_SHADOW, CircleShape)
                .background(colors.container, CircleShape)
                .border(1.dp, colors.separator, CircleShape)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onSearch)
                .semantics { contentDescription = "Search" },
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.text, modifier = Modifier.size(24.dp))
        }
    }
}

/** One tab: [icon] over [name], on the accent's soft pill while [selected]. */
@Composable
private fun RowScope.BarTab(name: String, icon: ImageVector, selected: Boolean, modifier: Modifier) {
    val colors = paper
    val tint = if (selected) colors.accent else colors.textSecondary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(TAB_SHAPE)
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .then(modifier),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A list's large title: the list's [title] at the top of the list, scrolling away with it, with its
 * [count] beside it when above 0, and the small [actions] on the right.
 */
@Composable
internal fun LargeTitle(title: String, count: Int?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f).padding(vertical = 4.dp).semantics(mergeDescendants = true) { heading() },
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = paper.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count != null && count > 0) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = paper.faint,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        actions()
    }
}
