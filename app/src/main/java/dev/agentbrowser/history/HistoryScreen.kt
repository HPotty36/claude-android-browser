package dev.agentbrowser.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.agentbrowser.browser.displayHost
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.PillField
import dev.agentbrowser.ui.ScreenScaffold
import dev.agentbrowser.ui.SectionLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

/** Pages visited in normal tabs, newest first under the day they were visited; searchable, and each removable. */
@Composable
fun HistoryScreen(history: HistoryRepository, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(TextFieldValue("")) }
    val changes by history.changes.collectAsState()
    val text = query.text.trim()
    val entries by produceState<List<HistoryEntry>?>(null, text, changes) {
        if (text.isNotEmpty()) delay(120)
        value = if (text.isEmpty()) history.recent(500) else history.search(text, 500)
    }
    var confirmClear by remember { mutableStateOf(false) }
    val rowColors = ListItemDefaults.colors(containerColor = Color.Transparent)

    ScreenScaffold(
        title = s.history,
        onBack = onBack,
        actions = {
            IconButton(onClick = { confirmClear = true }, enabled = entries.orEmpty().isNotEmpty()) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = s.clearHistory)
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            PillField(
                value = query,
                onValueChange = { query = it },
                placeholder = s.searchHistory,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                minHeight = 48.dp,
                leading = {
                    Icon(
                        Icons.Outlined.Search, contentDescription = null, tint = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, end = 8.dp).size(20.dp),
                    )
                },
            )
            val list = entries
            if (list != null && list.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(if (text.isEmpty()) s.noHistory else s.noMatchesFor(text), color = colors.onSurfaceVariant)
                }
                return@Column
            }
            val zone = remember { ZoneId.systemDefault() }
            val days = remember(list, zone) {
                val now = System.currentTimeMillis()
                list.orEmpty().groupBy { visitDay(it.visitedAt, now, zone) }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                days.forEach { (day, visits) ->
                    item(key = "day-$day") {
                        SectionLabel(
                            when (day) {
                                VisitDay.Today -> s.today
                                VisitDay.Yesterday -> s.yesterday
                                is VisitDay.On -> s.dayHeading(day.date)
                            },
                        )
                    }
                    items(visits, key = { it.url }) { entry ->
                        val time = Instant.ofEpochMilli(entry.visitedAt).atZone(zone).format(CLOCK)
                        ListItem(
                            headlineContent = { Text(entry.title.ifBlank { entry.url }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                Text("$time · ${displayHost(entry.url)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                IconButton(onClick = { scope.launch { history.delete(entry.url) } }) {
                                    Icon(Icons.Filled.Close, contentDescription = s.deleteFromHistory, tint = colors.onSurfaceVariant)
                                }
                            },
                            colors = rowColors,
                            modifier = Modifier.clickable { onOpen(entry.url) },
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(s.clearHistoryQuestion) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { history.clear() }
                }) { Text(s.clearHistory) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(s.cancel) } },
        )
    }
}
