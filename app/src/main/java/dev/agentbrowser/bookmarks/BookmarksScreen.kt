package dev.agentbrowser.bookmarks

import dev.agentbrowser.ui.AppMenu
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.produceState
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderDelete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.agentbrowser.browser.displayHost
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.ScreenScaffold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A menu entry with its icon. */
@Composable
private fun MenuItem(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = onClick,
    )
}

/** Shows what a deletion took and puts it back if asked. */
private fun CoroutineScope.offerUndo(snackbar: SnackbarHostState, message: String, undoLabel: String, undo: suspend () -> Unit) = launch {
    snackbar.currentSnackbarData?.dismiss()
    val result = snackbar.showSnackbar(message = message, actionLabel = undoLabel, duration = SnackbarDuration.Short)
    if (result == SnackbarResult.ActionPerformed) undo()
}

/**
 * Bookmarks a folder at a time. Folders open with a tap; a long press starts choosing bookmarks, to delete or move
 * many at once.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(
    repo: BookmarkRepository,
    onOpen: (url: String) -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
    iconFor: suspend (url: String) -> ImageBitmap? = { null },
) {
    val bookmarks by repo.all.collectAsState()
    val folders by repo.folders.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val colors = MaterialTheme.colorScheme
    val s = LocalStrings.current

    var folder by rememberSaveable { mutableStateOf("") }
    // A folder renamed or deleted away from under the screen gives way to the nearest one still there.
    LaunchedEffect(folder, folders) {
        if (folder.isNotEmpty() && folder !in folders) folder = ancestorsOf(folder).lastOrNull { it in folders }.orEmpty()
    }
    var choosing by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptySet<Long>()) }
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    val here = remember(bookmarks, folder) { bookmarks.filter { it.folder == folder } }
    val inside = remember(folders, folder) { subfolders(folders, folder) }
    val folderCounts = remember(bookmarks, inside) {
        if (inside.isEmpty()) emptyMap() else buildMap {
            val targets = inside.toSet()
            for (bookmark in bookmarks) {
                if (bookmark.folder.isEmpty()) continue
                for (ancestor in ancestorsOf(bookmark.folder)) {
                    if (ancestor in targets) put(ancestor, (get(ancestor) ?: 0) + 1)
                }
            }
        }
    }
    fun stopChoosing() {
        choosing = false
        chosen = emptySet()
    }
    BackHandler(enabled = choosing || folder.isNotEmpty()) { if (choosing) stopChoosing() else folder = parentOf(folder) }

    ScreenScaffold(
        title = when {
            choosing -> s.selectedCount(chosen.size)
            else -> folderLabel(folder, s)
        },
        onBack = {
            when {
                choosing -> stopChoosing()
                folder.isNotEmpty() -> folder = parentOf(folder)
                else -> onBack()
            }
        },
        actions = {
            if (choosing) {
                IconButton(onClick = { chosen = if (chosen.size == here.size) emptySet() else here.map { it.id }.toSet() }) {
                    Icon(Icons.Outlined.SelectAll, contentDescription = s.selectAll)
                }
                IconButton(onClick = { moving = true }, enabled = chosen.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = s.moveToFolder)
                }
                // Deleting many is undone from the snackbar rather than asked about first.
                IconButton(onClick = {
                    val ids = chosen
                    stopChoosing()
                    scope.launch {
                        val removal = repo.deleteMany(ids)
                        offerUndo(snackbarHost, s.bookmarksDeleted(removal.bookmarks.size), s.undo) { repo.restore(removal) }
                    }
                }, enabled = chosen.isNotEmpty()) {
                    Icon(Icons.Outlined.Delete, contentDescription = s.delete)
                }
            } else {
                IconButton(onClick = { naming = true }) { Icon(Icons.Outlined.CreateNewFolder, contentDescription = s.newFolder) }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = s.moreActions) }
                    AppMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MenuItem(s.select, Icons.Outlined.CheckBox, enabled = here.isNotEmpty()) {
                            menuOpen = false
                            choosing = true
                        }
                        if (folder.isNotEmpty()) {
                            MenuItem(s.renameFolder, Icons.Outlined.DriveFileRenameOutline) {
                                menuOpen = false
                                renaming = folder
                            }
                            MenuItem(s.deleteFolder, Icons.Outlined.FolderDelete) {
                                menuOpen = false
                                deleting = folder
                            }
                        }
                    }
                }
            }
        },
        snackbar = snackbarHost,
    ) { snackbar ->
        if (bookmarks.isEmpty() && folders.isEmpty()) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Outlined.BookmarkBorder, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(48.dp))
                Text(s.noBookmarks, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                TextButton(onClick = onImport) { Text(s.importTitle) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                if (inside.isEmpty() && here.isEmpty()) {
                    item(key = "empty") {
                        Text(s.emptyFolder, color = colors.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(24.dp))
                    }
                }
                items(inside, key = { "folder:$it" }) { path ->
                    val count = folderCounts[path] ?: 0
                    var rowMenu by remember { mutableStateOf(false) }
                    ListItem(
                        headlineContent = { Text(nameOf(path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(s.bookmarkCount(count)) },
                        leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null, tint = colors.primary) },
                        trailingContent = if (choosing) null else {
                            {
                                Box {
                                    IconButton(onClick = { rowMenu = true }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = s.moreActions, tint = colors.onSurfaceVariant)
                                    }
                                    AppMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                        MenuItem(s.renameFolder, Icons.Outlined.DriveFileRenameOutline) {
                                            rowMenu = false
                                            renaming = path
                                        }
                                        MenuItem(s.deleteFolder, Icons.Outlined.FolderDelete) {
                                            rowMenu = false
                                            deleting = path
                                        }
                                    }
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.animateItem().clickable(enabled = !choosing) { folder = path },
                    )
                }
                items(here, key = { it.id }) { bookmark ->
                    val isChosen = bookmark.id in chosen
                    var rowMenu by remember { mutableStateOf(false) }
                    val icon by produceState<ImageBitmap?>(null, bookmark.url) { value = iconFor(bookmark.url) }
                    ListItem(
                        headlineContent = { Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(displayHost(bookmark.url), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = {
                            if (choosing) {
                                Checkbox(checked = isChosen, onCheckedChange = null)
                            } else {
                                val bitmap = icon
                                if (bitmap != null) {
                                    Image(bitmap, contentDescription = null, modifier = Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)))
                                } else {
                                    Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(20.dp))
                                }
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (bookmark.pinned) {
                                    Icon(
                                        Icons.Filled.PushPin,
                                        contentDescription = s.showOnStartPage,
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (!choosing) {
                                    Box {
                                        IconButton(onClick = { rowMenu = true }) {
                                            Icon(Icons.Filled.MoreVert, contentDescription = s.moreActions, tint = colors.onSurfaceVariant)
                                        }
                                        AppMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                            MenuItem(s.editBookmark, Icons.Outlined.Edit) {
                                                rowMenu = false
                                                editing = bookmark
                                            }
                                            MenuItem(
                                                if (bookmark.pinned) s.removeFromStartPage else s.showOnStartPage,
                                                Icons.Outlined.PushPin,
                                            ) {
                                                rowMenu = false
                                                scope.launch { repo.setPinned(bookmark.id, !bookmark.pinned) }
                                            }
                                            MenuItem(s.delete, Icons.Outlined.Delete) {
                                                rowMenu = false
                                                scope.launch {
                                                    val removal = repo.delete(bookmark.id)
                                                    offerUndo(snackbar, s.bookmarkDeleted, s.undo) { repo.restore(removal) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = if (isChosen) colors.secondaryContainer else Color.Transparent,
                        ),
                        modifier = Modifier
                            .animateItem()
                            .semantics { if (choosing) selected = isChosen }
                            .combinedClickable(
                                onClick = {
                                    if (choosing) chosen = if (isChosen) chosen - bookmark.id else chosen + bookmark.id else onOpen(bookmark.url)
                                },
                                onLongClick = {
                                    choosing = true
                                    chosen = chosen + bookmark.id
                                },
                            ),
                    )
                }
            }
        }

        if (naming) {
            NameDialog(
                title = s.newFolder,
                initial = "",
                error = nameError,
                onErrorClear = { nameError = null },
                onConfirm = { name ->
                    scope.launch {
                        if (repo.createFolder(folder, name) == null) {
                            nameError = s.folderNameTaken
                        } else {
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
        renaming?.let { path ->
            NameDialog(
                title = s.renameFolder,
                initial = nameOf(path),
                error = nameError,
                onErrorClear = { nameError = null },
                onConfirm = { name ->
                    scope.launch {
                        val renamed = repo.renameFolder(path, name)
                        if (renamed == null) {
                            nameError = s.folderNameTaken
                        } else {
                            if (isWithin(folder, path)) folder = movedPath(folder, path, renamed)
                            renaming = null
                            nameError = null
                        }
                    }
                },
                onDismiss = {
                    renaming = null
                    nameError = null
                },
            )
        }
        deleting?.let { target ->
            val count = bookmarks.count { isWithin(it.folder, target) }
            fun done() {
                deleting = null
            }
            fun deleteFolder(keepBookmarks: Boolean) {
                done()
                scope.launch {
                    val removal = repo.deleteFolder(target, keepBookmarks)
                    if (isWithin(folder, target)) folder = parentOf(target)
                    offerUndo(snackbar, s.folderDeleted, s.undo) { repo.restore(removal) }
                }
            }
            AlertDialog(
                onDismissRequest = ::done,
                title = { Text(s.deleteFolderQuestion(nameOf(target))) },
                text = if (count > 0) {
                    { Text(s.folderHolds(count)) }
                } else {
                    null
                },
                confirmButton = {
                    Row {
                        when {
                            count > 0 -> {
                                TextButton(onClick = { deleteFolder(keepBookmarks = true) }) { Text(s.keepBookmarks) }
                                TextButton(onClick = { deleteFolder(keepBookmarks = false) }) { Text(s.deleteBookmarksToo, color = colors.error) }
                            }
                            else -> TextButton(onClick = { deleteFolder(keepBookmarks = false) }) { Text(s.delete, color = colors.error) }
                        }
                    }
                },
                dismissButton = { TextButton(onClick = ::done) { Text(s.cancel) } },
            )
        }
        if (moving) {
            FolderPickerDialog(
                folders = folders,
                initial = folder,
                title = s.moveToFolder,
                confirmLabel = s.move,
                onCreateFolder = repo::createFolder,
                onPick = { target ->
                    moving = false
                    val ids = chosen
                    stopChoosing()
                    scope.launch {
                        repo.move(ids, target)
                        snackbar.showSnackbar(s.bookmarksMoved, duration = SnackbarDuration.Short)
                    }
                },
                onDismiss = { moving = false },
            )
        }
        editing?.let { bookmark ->
            BookmarkDialog(
                title = s.editBookmark,
                initialName = bookmark.title,
                initialFolder = bookmark.folder,
                initialPinned = bookmark.pinned,
                folders = folders,
                onCreateFolder = repo::createFolder,
                onSave = { name, target, pinned ->
                    editing = null
                    scope.launch { repo.update(bookmark.id, name, target, pinned) }
                },
                onDelete = {
                    editing = null
                    scope.launch {
                        val removal = repo.delete(bookmark.id)
                        offerUndo(snackbar, s.bookmarkDeleted, s.undo) { repo.restore(removal) }
                    }
                },
                onDismiss = { editing = null },
            )
        }
    }
}
