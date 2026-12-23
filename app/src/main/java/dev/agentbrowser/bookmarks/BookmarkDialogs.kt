package dev.agentbrowser.bookmarks

import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.Strings
import kotlinx.coroutines.launch

/** What a folder is called on screen; the top level is the bookmarks themselves. */
fun folderLabel(path: String, s: Strings): String = if (path.isEmpty()) s.bookmarks else nameOf(path)

/** Asks for a name: a new folder's, or a folder's new one. [error] stays under the field until the text changes. */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
    onErrorClear: () -> Unit = {},
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf(initial) }
    var shownError by remember(error) { mutableStateOf(error) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (shownError != null) {
                        shownError = null
                        onErrorClear()
                    }
                },
                label = { Text(s.folderName) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onConfirm(name) }),
                isError = shownError != null,
                supportingText = shownError?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(s.ok) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

/**
 * Picks a folder from every one there is, the top level first. A new folder can be made inside the one picked,
 * and is picked once made.
 */
@Composable
fun FolderPickerDialog(
    folders: List<String>,
    initial: String,
    title: String,
    confirmLabel: String,
    onCreateFolder: suspend (parent: String, name: String) -> String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(initial) }
    var naming by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    val ordered = remember(folders) { listOf("") + folders.sortedBy { it.lowercase() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(ordered, key = { "f:$it" }) { path ->
                    val picked = path == chosen
                    val depth = path.count { it == '/' }.coerceAtMost(6)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(selected = picked, role = Role.RadioButton) { chosen = path }
                            .padding(start = (12 + 16 * depth + if (path.isEmpty()) 0 else 16).dp, end = 12.dp)
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (path.isEmpty()) Icons.Outlined.Bookmarks else Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = if (picked) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            folderLabel(path, s),
                            color = if (picked) colors.primary else colors.onSurface,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (picked) Icon(Icons.Filled.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    }
                }
                item(key = "new") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { naming = true }
                            .padding(horizontal = 12.dp)
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(s.newFolder, color = colors.primary, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(chosen) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
    if (naming) {
        NameDialog(
            title = s.newFolder,
            initial = "",
            error = nameError,
            onErrorClear = { nameError = null },
            onConfirm = { name ->
                scope.launch {
                    val made = onCreateFolder(chosen, name)
                    if (made == null) {
                        nameError = s.folderNameTaken
                    } else {
                        chosen = made
                        naming = false
                        nameError = null
                    }
                }
            },
            onDismiss = {
                naming = false
                nameError = null
            },
        )
    }
}

/** Saving a page, or changing a saved one: its name, its folder and whether the start page shows it. */
@Composable
fun BookmarkDialog(
    title: String,
    initialName: String,
    initialFolder: String,
    initialPinned: Boolean,
    folders: List<String>,
    onCreateFolder: suspend (parent: String, name: String) -> String?,
    onSave: (name: String, folder: String, pinned: Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initialName) }
    var folder by remember { mutableStateOf(initialFolder) }
    var pinned by remember { mutableStateOf(initialPinned) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.bookmarkTitle) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(12.dp))
                Text(s.folder, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { picking = true }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (folder.isEmpty()) Icons.Outlined.Bookmarks else Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (folder.isEmpty()) s.bookmarks else folder.replace("/", " › "),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(value = pinned, role = Role.Checkbox) { pinned = it }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = pinned, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(s.showOnStartPage, style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, folder, pinned) }) { Text(s.save) } },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(s.delete, color = colors.error) }
                TextButton(onClick = onDismiss) { Text(s.cancel) }
            }
        },
    )
    if (picking) {
        FolderPickerDialog(
            folders = folders,
            initial = folder,
            title = s.folder,
            confirmLabel = s.ok,
            onCreateFolder = onCreateFolder,
            onPick = {
                folder = it
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}
