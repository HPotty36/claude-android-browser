package dev.agentbrowser.prompt

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.widget.Toast
import dev.agentbrowser.ui.LocalStrings
import java.time.LocalDate
import java.time.LocalTime

/** Shows [prompt] the way the user answers it: a dialog, a calendar, the system's file picker or share sheet. */
@Composable
fun PagePromptDialog(prompt: PagePrompt) {
    when (prompt) {
        is PagePrompt.Message -> MessageDialog(prompt)
        is PagePrompt.Question -> QuestionDialog(prompt)
        is PagePrompt.Input -> InputDialog(prompt)
        is PagePrompt.SignIn -> SignInDialog(prompt)
        is PagePrompt.Options -> OptionsDialog(prompt)
        is PagePrompt.DateTime -> DateTimeDialog(prompt)
        is PagePrompt.ColorPick -> ColorDialog(prompt)
        is PagePrompt.Files -> FilesPrompt(prompt)
        is PagePrompt.LeavePage -> LeavePageDialog(prompt)
        is PagePrompt.Resend -> ResendDialog(prompt)
        is PagePrompt.Popup -> PopupDialog(prompt)
        is PagePrompt.Share -> ShareSheet(prompt)
    }
}

/** Who is asking: the page, or a site shown inside it. */
@Composable
private fun Heading(source: DialogSource) {
    val s = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(s.pageSays(source.site), style = MaterialTheme.typography.titleMedium)
        source.inside?.let { Text(s.shownInside(it), style = MaterialTheme.typography.bodySmall) }
    }
}

/** A page's message can run long; it scrolls rather than pushing the buttons off screen. */
@Composable
private fun Body(text: String) {
    Text(text, Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()))
}

@Composable
private fun MessageDialog(prompt: PagePrompt.Message) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = prompt::ok,
        title = { Heading(prompt.source) },
        text = { Body(prompt.message) },
        confirmButton = { TextButton(onClick = prompt::ok) { Text(s.ok) } },
        dismissButton = { StopButton(prompt) },
    )
}

@Composable
private fun QuestionDialog(prompt: PagePrompt.Question) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = { prompt.answer(false) },
        title = { Heading(prompt.source) },
        text = { Body(prompt.message) },
        confirmButton = { TextButton(onClick = { prompt.answer(true) }) { Text(s.ok) } },
        dismissButton = {
            Row {
                StopButton(prompt)
                TextButton(onClick = { prompt.answer(false) }) { Text(s.cancel) }
            }
        },
    )
}

@Composable
private fun InputDialog(prompt: PagePrompt.Input) {
    val s = LocalStrings.current
    var text by remember(prompt) { mutableStateOf(prompt.defaultValue) }
    AlertDialog(
        onDismissRequest = prompt::dismiss,
        title = { Heading(prompt.source) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (prompt.message.isNotBlank()) Body(prompt.message)
                OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { prompt.submit(text) }) { Text(s.ok) } },
        dismissButton = {
            Row {
                StopButton(prompt)
                TextButton(onClick = prompt::dismiss) { Text(s.cancel) }
            }
        },
    )
}

/** Offered once a page shows dialog after dialog: the way out of a page that would never stop. */
@Composable
private fun StopButton(prompt: PagePrompt) {
    if (prompt.canStopPage) TextButton(onClick = prompt::stopPage) { Text(LocalStrings.current.stopDialogs) }
}

@Composable
private fun SignInDialog(prompt: PagePrompt.SignIn) {
    val s = LocalStrings.current
    var username by remember(prompt) { mutableStateOf(prompt.username) }
    var password by remember(prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = prompt::dismiss,
        title = { Text(s.signInTo(prompt.site), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (prompt.message.isNotBlank()) {
                    Text(prompt.message.take(200), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (prompt.failedBefore) Text(s.signInFailed, color = MaterialTheme.colorScheme.error)
                if (prompt.needsUsername) {
                    OutlinedTextField(username, { username = it }, label = { Text(s.username) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    password, { password = it }, label = { Text(s.password) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { prompt.submit(username, password) }) { Text(s.signIn) } },
        dismissButton = { TextButton(onClick = prompt::dismiss) { Text(s.cancel) } },
    )
}

/** A `<select>`: one pick answers it at once; with several allowed, the user ticks and confirms. */
@Composable
private fun OptionsDialog(prompt: PagePrompt.Options) {
    val s = LocalStrings.current
    val initial = prompt.rows.filterIsInstance<OptionRow.Option>().filter { it.selected }.map { it.id }.toSet()
    var ticked by remember(prompt) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = prompt::dismiss,
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(prompt.rows) { row ->
                    when (row) {
                        OptionRow.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        is OptionRow.Heading -> Text(
                            row.label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                        is OptionRow.Option -> Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = row.enabled) {
                                    if (prompt.multiple) ticked = if (row.id in ticked) ticked - row.id else ticked + row.id
                                    else prompt.choose(listOf(row.id))
                                }
                                .padding(start = (row.indent * 16).dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (prompt.multiple) Checkbox(row.id in ticked, onCheckedChange = null, enabled = row.enabled)
                            else RadioButton(row.selected, onClick = null, enabled = row.enabled)
                            Text(
                                row.label, Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                                color = if (row.enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (prompt.multiple) TextButton(onClick = { prompt.choose(ticked.toList()) }) { Text(s.ok) }
        },
        dismissButton = { TextButton(onClick = prompt::dismiss) { Text(s.cancel) } },
    )
}

/** A date field gets the calendar, a time field the clock, a date-and-time field one after the other. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeDialog(prompt: PagePrompt.DateTime) {
    key(prompt) {
        val s = LocalStrings.current
        val context = LocalContext.current
        val kind = prompt.kind
        var day by remember(prompt) { mutableStateOf(parseDay(kind, prompt.value)) }
        var choosingTime by remember(prompt) { mutableStateOf(kind == DateKind.TIME) }
        val clear: @Composable () -> Unit = {
            if (prompt.value.isNotEmpty()) TextButton(onClick = prompt::clear) { Text(s.clear) }
        }
        if (!choosingTime) {
            val min = parseDay(kind, prompt.min)
            val max = parseDay(kind, prompt.max)
            val state = rememberDatePickerState(
                initialSelectedDateMillis = day?.takeIf { it.year in DatePickerDefaults.YearRange }?.let(::utcMillis),
                selectableDates = object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                        return inRange(kind, dayOfUtcMillis(utcTimeMillis), min, max)
                    }
                },
            )
            DatePickerDialog(
                onDismissRequest = prompt::dismiss,
                confirmButton = {
                    TextButton(
                        enabled = state.selectedDateMillis != null,
                        onClick = {
                            val picked = state.selectedDateMillis?.let(::dayOfUtcMillis) ?: return@TextButton
                            if (kind == DateKind.DATE_TIME) {
                                day = picked
                                choosingTime = true
                            } else {
                                prompt.set(formatValue(kind, picked, null))
                            }
                        },
                    ) { Text(s.ok) }
                },
                dismissButton = {
                    Row {
                        clear()
                        TextButton(onClick = prompt::dismiss) { Text(s.cancel) }
                    }
                },
            ) { DatePicker(state) }
        } else {
            val time = parseClock(kind, prompt.value) ?: LocalTime.now().withSecond(0).withNano(0)
            val state = rememberTimePickerState(time.hour, time.minute, is24Hour = DateFormat.is24HourFormat(context))
            AlertDialog(
                onDismissRequest = prompt::dismiss,
                title = { Text(s.setTime, style = MaterialTheme.typography.titleMedium) },
                text = { TimePicker(state) },
                confirmButton = {
                    TextButton(onClick = { prompt.set(formatValue(kind, day, LocalTime.of(state.hour, state.minute))) }) { Text(s.ok) }
                },
                dismissButton = {
                    Row {
                        clear()
                        TextButton(onClick = prompt::dismiss) { Text(s.cancel) }
                    }
                },
            )
        }
    }
}

private val PALETTE = listOf(
    "#000000", "#5f6368", "#9aa0a6", "#ffffff", "#d93025", "#f29900", "#fbbc04", "#188038",
    "#12b5cb", "#1a73e8", "#9334e6", "#e52592",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorDialog(prompt: PagePrompt.ColorPick) {
    val s = LocalStrings.current
    var hex by remember(prompt) { mutableStateOf(prompt.value) }
    val chosen = normalizeColor(hex)
    AlertDialog(
        onDismissRequest = prompt::dismiss,
        title = { Text(s.chooseColor, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    (prompt.suggested + PALETTE).distinct().forEach { color ->
                        val swatch = Color(android.graphics.Color.parseColor(color))
                        Box(
                            Modifier.size(36.dp)
                                .border(if (color == chosen) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .padding(3.dp)
                                .background(swatch, CircleShape)
                                .clickable { hex = color },
                        )
                    }
                }
                OutlinedTextField(hex, { hex = it }, label = { Text(s.hexColor) }, singleLine = true, isError = chosen == null)
            }
        },
        confirmButton = { TextButton(enabled = chosen != null, onClick = { chosen?.let(prompt::set) }) { Text(s.ok) } },
        dismissButton = { TextButton(onClick = prompt::dismiss) { Text(s.cancel) } },
    )
}

/** The system's file picker, asked for the types the field takes; several files when the field takes several. */
private class PickFiles : ActivityResultContract<Pair<Array<String>, Boolean>, List<Uri>>() {
    override fun createIntent(context: Context, input: Pair<Array<String>, Boolean>): Intent {
        val (types, multiple) = input
        return Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(types.singleOrNull() ?: "*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
            .apply { if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types) }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        intent.clipData?.let { clip -> return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }
        return listOfNotNull(intent.data)
    }
}

/**
 * A file field: straight to the picker or the camera when there is one way to answer, otherwise the user picks
 * where the file comes from. Taking a photo needs Android's camera permission, asked for at that moment.
 */
@Composable
private fun FilesPrompt(prompt: PagePrompt.Files) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var launched by remember(prompt) { mutableStateOf(prompt.launched) }
    val taken: (Boolean) -> Unit = { ok ->
        val capture = prompt.pendingCapture
        prompt.pendingCapture = null
        if (ok && capture != null) {
            prompt.taken(capture)
        } else {
            capture?.file?.delete()
            prompt.dismiss()
        }
    }
    val pickFiles = rememberLauncherForActivityResult(PickFiles()) { uris -> prompt.pick(uris) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), taken)
    val video = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo(), taken)

    fun camera(source: FileSource) {
        val capture = prompt.newCapture(video = source == FileSource.VIDEO)
        prompt.pendingCapture = capture
        try {
            if (source == FileSource.VIDEO) video.launch(capture.uri) else photo.launch(capture.uri)
        } catch (e: Exception) {
            prompt.pendingCapture = null
            capture.file.delete()
            throw e
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val source = prompt.waitingFor
        prompt.waitingFor = null
        if (granted && source != null) {
            runCatching { camera(source) }.onFailure { prompt.dismiss() }
        } else {
            val activity = context as? Activity
            if (activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                Toast.makeText(context, s.permissionOffInAndroid, Toast.LENGTH_LONG).show()
            }
            prompt.dismiss()
        }
    }

    fun start(source: FileSource) {
        prompt.launched = true
        launched = true
        try {
            when {
                source == FileSource.FILES -> pickFiles.launch(pickerTypes(prompt.types) to prompt.multiple)
                context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> camera(source)
                else -> {
                    prompt.waitingFor = source
                    permission.launch(Manifest.permission.CAMERA)
                }
            }
        } catch (_: Exception) {
            prompt.dismiss()
        }
    }

    val only = prompt.sources.singleOrNull()
    if (only != null) {
        LaunchedEffect(prompt) { if (!prompt.launched) start(only) }
    } else if (!launched) {
        AlertDialog(
            onDismissRequest = prompt::dismiss,
            title = { Text(s.uploadFile, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    prompt.sources.forEach { source ->
                        val (icon, label) = when (source) {
                            FileSource.FILES -> Icons.Outlined.FolderOpen to s.chooseFiles
                            FileSource.PHOTO -> Icons.Outlined.PhotoCamera to s.takePhoto
                            FileSource.VIDEO -> Icons.Outlined.Videocam to s.recordVideo
                        }
                        SourceRow(icon, label) { start(source) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = prompt::dismiss) { Text(s.cancel) } },
        )
    }
}

@Composable
private fun SourceRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null)
        Text(label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LeavePageDialog(prompt: PagePrompt.LeavePage) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = { prompt.leave(false) },
        title = { Text(s.leavePageTitle, style = MaterialTheme.typography.titleMedium) },
        text = { Text(s.leavePageText) },
        confirmButton = { TextButton(onClick = { prompt.leave(true) }) { Text(s.leave) } },
        dismissButton = { TextButton(onClick = { prompt.leave(false) }) { Text(s.stay) } },
    )
}

@Composable
private fun ResendDialog(prompt: PagePrompt.Resend) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = { prompt.resend(false) },
        title = { Text(s.resendTitle, style = MaterialTheme.typography.titleMedium) },
        text = { Text(s.resendText) },
        confirmButton = { TextButton(onClick = { prompt.resend(true) }) { Text(s.resend) } },
        dismissButton = { TextButton(onClick = { prompt.resend(false) }) { Text(s.cancel) } },
    )
}

@Composable
private fun PopupDialog(prompt: PagePrompt.Popup) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = { prompt.open(false) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.popupBlocked(prompt.site), style = MaterialTheme.typography.bodyLarge)
                prompt.target?.takeIf { it.isNotBlank() && it != "about:blank" }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
                Text(s.blockLasts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { prompt.open(true) }) { Text(s.open) } },
        dismissButton = { TextButton(onClick = prompt::block) { Text(s.permissionBlock) } },
    )
}

@Composable
private fun ShareSheet(prompt: PagePrompt.Share) {
    val context = LocalContext.current
    LaunchedEffect(prompt) {
        val text = listOfNotNull(prompt.text?.takeIf { it.isNotBlank() }, prompt.url?.takeIf { it.isNotBlank() }).joinToString("\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        prompt.heading?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        val shown = runCatching { context.startActivity(Intent.createChooser(send, null)) }.isSuccess
        prompt.shared(shown)
    }
}
