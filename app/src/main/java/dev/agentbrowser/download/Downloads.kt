package dev.agentbrowser.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.agentbrowser.MainActivity
import dev.agentbrowser.ui.Strings
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** The folder inside the phone's Download folder that files go to. */
const val DOWNLOAD_FOLDER = "AgenticBrowser"

/** The extra on the intent a download's notification opens the app with. */
const val SHOW_DOWNLOADS = "show_downloads"

private const val CHANNEL = "downloads"

/** One download on its way, as the list shows it. */
class DownloadTask internal constructor(val id: Int, val name: String) {
    internal val _progress = MutableStateFlow<Float?>(null)
    internal val _failed = MutableStateFlow(false)
    /** 0..1, or null while the size is not known. */
    val progress: StateFlow<Float?> = _progress
    val failed: StateFlow<Boolean> = _failed
    internal var job: Job? = null
}

/** A file already saved on the phone. */
data class SavedFile(val uri: Uri, val name: String, val bytes: Long, val mime: String?)

sealed interface DownloadEvent {
    data class Started(val name: String) : DownloadEvent
    data class Finished(val name: String) : DownloadEvent
    data class Failed(val name: String) : DownloadEvent
}

/**
 * Saves files to the phone's Download/AgenticBrowser folder: the ones a page offers, and the ones the app
 * fetches from an address itself. Runs while the app is alive; a download on its way is lost when the
 * system closes the app.
 */
class Downloads(
    private val context: Context,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val strings: () -> Strings,
) {
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    /** Downloads on their way and the ones that failed, newest first. */
    val tasks: StateFlow<List<DownloadTask>> = _tasks

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<DownloadEvent> = _events

    private val _version = MutableStateFlow(0)
    /** Goes up whenever a file is saved or deleted, so the list of saved files knows to read again. */
    val version: StateFlow<Int> = _version

    private val nextId = AtomicInteger(1)

    /** Saves what a page handed over. [body] is closed here, whatever happens. */
    fun save(name: String, mime: String?, length: Long?, body: InputStream) {
        start(name, mime, onEnd = { runCatching { body.close() } }) { out, onProgress -> copy(body, out, length, onProgress) }
    }

    /** Fetches [url] and saves it as [name]. */
    fun fetch(url: String, name: String, mime: String?) {
        start(name, mime) { out, onProgress ->
            val call = client.newCall(Request.Builder().url(url).build())
            val cancelHandle = kotlin.coroutines.coroutineContext[Job]?.invokeOnCompletion {
                if (it is CancellationException) call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("empty answer")
                    body.byteStream().use { copy(it, out, body.contentLength().takeIf { size -> size > 0 }, onProgress) }
                }
            } finally {
                cancelHandle?.dispose()
            }
        }
    }

    fun cancel(task: DownloadTask) {
        task.job?.cancel()
        dismiss(task)
    }

    /** Takes a failed download off the list. */
    fun dismiss(task: DownloadTask) {
        _tasks.update { it - task }
        notifications()?.cancel(task.id)
    }

    private fun start(
        name: String,
        mime: String?,
        onEnd: () -> Unit = {},
        write: suspend (OutputStream, (Float?) -> Unit) -> Unit,
    ) {
        val task = DownloadTask(nextId.getAndIncrement(), name)
        _tasks.update { listOf(task) + it }
        _events.tryEmit(DownloadEvent.Started(name))
        task.job = scope.launch(Dispatchers.IO) {
            var shown = -1
            try {
                if (isActive) notifyProgress(task, null)
                store(name, mime) { out ->
                    write(out) { progress ->
                        task._progress.value = progress
                        // The notification is told once per percent, not once per piece read.
                        val percent = progress?.let { (it * 100).toInt() } ?: -1
                        if (percent != shown && isActive) {
                            shown = percent
                            notifyProgress(task, progress)
                        }
                    }
                }
                _tasks.update { it - task }
                _version.update { it + 1 }
                notifyDone(task)
                _events.tryEmit(DownloadEvent.Finished(name))
            } catch (e: CancellationException) {
                notifications()?.cancel(task.id)
                throw e
            } catch (e: Exception) {
                task._failed.value = true
                notifications()?.cancel(task.id)
                _events.tryEmit(DownloadEvent.Failed(name))
            } finally {
                onEnd()
            }
        }
    }

    private suspend fun copy(input: InputStream, out: OutputStream, length: Long?, onProgress: (Float?) -> Unit) {
        val buffer = ByteArray(64 shl 10)
        var done = 0L
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            done += read
            onProgress(if (length != null && length > 0) (done.toFloat() / length).coerceAtMost(1f) else null)
        }
    }

    /** Opens the place the file goes to, lets [write] fill it, and removes it again when that fails. */
    private suspend fun store(name: String, mime: String?, write: suspend (OutputStream) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Before Android 10 the shared Download folder needs a permission; the app's own folder does not.
            val dir = context.getExternalFilesDir("download") ?: throw IOException("no place to save")
            val file = unusedFile(dir, name)
            try {
                file.outputStream().use { write(it) }
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
            return
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            if (mime != null) put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/$DOWNLOAD_FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no place to save")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("no place to save")).use { write(it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            withContext(kotlinx.coroutines.NonCancellable) { runCatching { resolver.delete(uri, null, null) } }
            throw e
        }
    }

    private fun unusedFile(dir: File, name: String): File {
        val safeName = downloadFileName("attachment; filename=\"$name\"", "", null)
        val stem = safeName.substringBeforeLast('.')
        val ending = safeName.substringAfterLast('.', "").let { if (it.isEmpty() || it == safeName) "" else ".$it" }
        val base = dir.canonicalFile
        var file = File(base, safeName)
        var count = 1
        while (file.exists()) file = File(base, "$stem (${count++})$ending")
        check(file.canonicalFile.parentFile == base) { "unexpected download path" }
        return file
    }

    /**
     * The files this app saved, newest first. Android shows an app only the files it made itself,
     * so files saved before a reinstall are still in the folder but not in this list.
     */
    suspend fun saved(): List<SavedFile> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val authority = "${context.packageName}.files"
            return@withContext context.getExternalFilesDir("download")?.listFiles().orEmpty()
                .filter { it.isFile }
                .sortedByDescending { it.lastModified() }
                .mapNotNull { file ->
                    val uri = runCatching { androidx.core.content.FileProvider.getUriForFile(context, authority, file) }.getOrNull()
                        ?: return@mapNotNull null
                    val ext = file.name.substringAfterLast('.', "").lowercase()
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                    SavedFile(uri, file.name, file.length(), mime)
                }
        }
        val columns = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE,
        )
        val found = mutableListOf<SavedFile>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                arrayOf("Download/$DOWNLOAD_FOLDER/%"),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { rows ->
                while (rows.moveToNext()) {
                    found += SavedFile(
                        uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, rows.getLong(0)),
                        name = rows.getString(1).orEmpty(),
                        bytes = rows.getLong(2),
                        mime = rows.getString(3),
                    )
                }
            }
        }
        found
    }

    suspend fun delete(file: SavedFile) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (file.uri.scheme == "file") File(file.uri.path.orEmpty()).delete()
                else context.contentResolver.delete(file.uri, null, null)
            }
        }
        _version.update { it + 1 }
    }

    // Notifications. Without the permission (Android 13 and later ask for it) these calls do nothing.

    private fun notifications(): NotificationManager? =
        context.getSystemService(NotificationManager::class.java)?.takeIf { it.areNotificationsEnabled() }

    private fun builder(manager: NotificationManager, task: DownloadTask): Notification.Builder {
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, strings().downloads, NotificationManager.IMPORTANCE_LOW))
        }
        val open = Intent(context, MainActivity::class.java).putExtra(SHOW_DOWNLOADS, true)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return Notification.Builder(context, CHANNEL)
            .setContentTitle(task.name)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, flags))
    }

    private fun notifyProgress(task: DownloadTask, progress: Float?) {
        val manager = notifications() ?: return
        val notification = builder(manager, task)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .build()
        runCatching { manager.notify(task.id, notification) }
    }

    private fun notifyDone(task: DownloadTask) {
        val manager = notifications() ?: return
        val notification = builder(manager, task)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentText(strings().downloadSaved)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(task.id, notification) }
    }
}
