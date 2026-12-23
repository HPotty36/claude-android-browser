package dev.agentbrowser.prompt

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import java.util.WeakHashMap
import kotlin.concurrent.thread
import org.mozilla.geckoview.GeckoSession

/**
 * Whether a file an app's picker answered with may be read for a page: one held by another app. A picker could
 * also name one of this app's own files (its saved passwords, a photo taken for another page), and the page
 * would then be sent it.
 */
fun isOutsideFile(scheme: String?, authority: String?, appPackage: String): Boolean {
    // "0@authority" names the same provider for a given user of the phone.
    val provider = authority?.substringAfterLast('@').orEmpty()
    return scheme == "content" && provider.isNotEmpty() && provider != appPackage && !provider.startsWith("$appPackage.")
}

/**
 * The files pages are given: copies of what the user picked, and photos and videos taken for a page. The page
 * reads them when it likes, so they are kept while its tab is open and deleted when it closes; what an earlier
 * run of the app left behind goes when the next one starts.
 */
class UploadFiles(context: Context) {
    internal val context: Context = context.applicationContext
    private val picked = File(context.cacheDir, "uploads")
    private val taken = File(context.cacheDir, "captures")
    private val folders = WeakHashMap<GeckoSession, String>()

    /** A photo or video about to be taken: where it goes, and the link the camera app writes it through. */
    class Capture internal constructor(internal val file: File, val uri: Uri)

    private fun folder(root: File, session: GeckoSession): File {
        val name = synchronized(folders) { folders.getOrPut(session) { UUID.randomUUID().toString() } }
        return File(root, name).apply { mkdirs() }
    }

    fun newCapture(session: GeckoSession, video: Boolean): Capture {
        val now = System.currentTimeMillis()
        val file = File(folder(taken, session), if (video) "VID_$now.mp4" else "IMG_$now.jpg")
        return Capture(file, FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    }

    /** The name the user knows a picked file by, kept so the page sees it. */
    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /**
     * A copy of a picked file the engine can read as a plain file, under its own name; null when it cannot be
     * read. Picked files are often only lent to the app for a moment, so the page gets a copy.
     */
    fun copyFor(session: GeckoSession, uri: Uri): Uri? {
        if (!isOutsideFile(uri.scheme, uri.authority, context.packageName)) return null
        val name = listOf(displayName(uri), uri.lastPathSegment)
            .firstNotNullOfOrNull { candidate ->
                candidate?.substringAfterLast('/')?.substringAfterLast('\\')
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "." && it != ".." }
            } ?: "file"
        // Two files of one name may be picked together, so each has a folder to itself.
        val dir = File(folder(picked, session), UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(dir, name)
        return runCatching {
            check(file.canonicalFile.parentFile == dir.canonicalFile) { "unexpected upload path" }
            context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            Uri.fromFile(file)
        }.onFailure {
            dir.deleteRecursively()
        }.getOrNull()
    }

    /** Deletes what the pages of a closed tab were given. */
    fun drop(session: GeckoSession) {
        val name = synchronized(folders) { folders.remove(session) } ?: return
        delete(listOf(File(picked, name), File(taken, name)))
    }

    /** Deletes everything there is now. */
    fun clear() = delete(picked.listFiles().orEmpty().toList() + taken.listFiles().orEmpty())

    private fun delete(files: List<File>) {
        if (files.isNotEmpty()) thread(name = "uploads-delete") { files.forEach { it.deleteRecursively() } }
    }
}
