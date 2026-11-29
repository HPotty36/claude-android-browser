package dev.agentbrowser.browser

import dev.agentbrowser.ui.AppMenu
import dev.agentbrowser.ui.LocalStrings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.agentbrowser.R

data class Shortcut(val id: Long, val title: String, val url: String)

/**
 * What a blank tab shows: the mark at the centre, and under it the bookmarks the user pinned to the start page,
 * each with its site's own icon. A long press takes one off.
 */
@Composable
fun StartPage(
    bookmarks: List<Shortcut>,
    onOpen: (url: String) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    iconFor: suspend (url: String) -> ImageBitmap? = { null },
    onUnpin: (id: Long) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shortcuts = bookmarks.take(12)
    Surface(color = colors.surface, modifier = modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // The background runs under a floating bar; the mark and the bookmarks keep clear of it.
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 20.dp).padding(bottom = bottomInset),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(if (shortcuts.isEmpty()) 1f else 0.7f))
            Icon(
                painterResource(R.drawable.ic_mark),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(if (shortcuts.isEmpty()) 128.dp else 96.dp),
            )
            if (shortcuts.isNotEmpty()) {
                Spacer(Modifier.height(48.dp))
                shortcuts.chunked(4).forEach { row ->
                    // A short row sits in the middle, under the mark.
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        row.forEach { shortcut -> ShortcutTile(shortcut, onOpen, iconFor, onUnpin, Modifier.width(72.dp)) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutTile(
    shortcut: Shortcut,
    onOpen: (String) -> Unit,
    iconFor: suspend (String) -> ImageBitmap?,
    onUnpin: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current
    val icon by produceState<ImageBitmap?>(null, shortcut.url) { value = iconFor(shortcut.url) }
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(onClick = { onOpen(shortcut.url) }, onLongClick = { menu = true })
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(56.dp).background(colors.surfaceContainerHigh, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = icon
                if (bitmap != null) {
                    Image(bitmap, contentDescription = null, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
                } else {
                    Text(
                        shortcut.title.trim().take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                shortcut.title,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        AppMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(s.removeFromStartPage) },
                onClick = {
                    menu = false
                    onUnpin(shortcut.id)
                },
            )
        }
    }
}
