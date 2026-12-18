package dev.agentbrowser.prompt

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

private const val DAY_MS = 86_400_000L

/** Removes what an earlier day left in [dir]; a page has long since read it. */
private fun sweep(dir: File, now: Long) {
    dir.listFiles()?.forEach { if (now - it.lastModified() > DAY_MS) it.deleteRecursively() }
}

/** Where the camera app puts a photo or video taken for a page, as a link it may write to. */
fun captureTarget(context: Context, video: Boolean): Uri {
    val dir = File(context.cacheDir, "captures").apply { mkdirs() }
    val now = System.currentTimeMillis()
    sweep(dir, now)
    val file = File(dir, if (video) "VID_$now.mp4" else "IMG_$now.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

/** The name the user knows a picked file by, kept so the page sees it. */
private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()

/**
 * A copy of a picked file the engine can read as a plain file, under its own name; null when it cannot be read.
 * Files the user picks are often only lent to the app for a moment, so the page gets a copy.
 */
fun localCopy(context: Context, uri: Uri): Uri? {
    if (uri.scheme == "file") return uri
    val root = File(context.cacheDir, "uploads").apply { mkdirs() }
    sweep(root, System.currentTimeMillis())
    val name = displayName(context, uri)?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    val file = File(File(root, UUID.randomUUID().toString()).apply { mkdirs() }, name)
    return runCatching {
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        Uri.fromFile(file)
    }.getOrNull()
}
