package dev.agentbrowser.download

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.ScreenScaffold
import kotlinx.coroutines.launch

/** A file's size the way a person reads it: "3.4 MB". */
fun readableSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(java.util.Locale.ROOT, bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(java.util.Locale.ROOT, bytes / (1024.0 * 1024 * 1024))
}

/** Downloads on their way, then the files already saved. A saved file opens in whichever app takes its kind. */
@Composable
fun DownloadsScreen(downloads: Downloads, onBack: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by downloads.tasks.collectAsState()
    val version by downloads.version.collectAsState()
    val saved by produceState<List<SavedFile>?>(null, version) { value = downloads.saved() }
    val rowColors = ListItemDefaults.colors(containerColor = Color.Transparent)
    val colors = MaterialTheme.colorScheme

    ScreenScaffold(title = s.downloads, onBack = onBack) {
        if (tasks.isEmpty() && saved?.isEmpty() == true) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(s.noDownloads, color = colors.onSurfaceVariant)
            }
            return@ScreenScaffold
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(tasks, key = { "task-${it.id}" }) { task ->
                val progress by task.progress.collectAsState()
                val failed by task.failed.collectAsState()
                ListItem(
                    headlineContent = { Text(task.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val done = progress
                        when {
                            failed -> Text(s.downloadFailed, color = colors.error)
                            done == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                            else -> LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        }
                    },
                    trailingContent = {
                        IconButton(onClick = { if (failed) downloads.dismiss(task) else downloads.cancel(task) }) {
                            Icon(Icons.Filled.Close, contentDescription = if (failed) s.clear else s.cancel)
                        }
                    },
                    colors = rowColors,
                )
            }
            items(saved.orEmpty(), key = { it.uri.toString() }) { file ->
                ListItem(
                    headlineContent = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(readableSize(file.bytes)) },
                    trailingContent = {
                        IconButton(onClick = { scope.launch { downloads.delete(file) } }) {
                            Icon(Icons.Outlined.Delete, contentDescription = s.delete, tint = colors.onSurfaceVariant)
                        }
                    },
                    colors = rowColors,
                    modifier = Modifier.clickable {
                        val ext = file.name.substringAfterLast('.', "").takeIf { it != file.name }?.lowercase()
                        val byName = ext?.let { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                        val serverMime = file.mime?.takeUnless {
                            it.equals("application/vnd.android.package-archive", ignoreCase = true) && ext != "apk"
                        }
                        val open = Intent(Intent.ACTION_VIEW)
                            .setDataAndType(file.uri, byName ?: serverMime ?: "*/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        val opened = runCatching { context.startActivity(Intent.createChooser(open, null)) }.isSuccess
                        if (!opened) Toast.makeText(context, s.noAppForFile, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }
}
