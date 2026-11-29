package dev.agentbrowser.bookmarks

/*
 * A folder is named by its path: the names of the folders it is in and its own, joined with "/".
 * "" is the top level, where bookmarks without a folder live.
 */

fun parentOf(path: String): String = path.substringBeforeLast('/', "")

fun nameOf(path: String): String = path.substringAfterLast('/')

fun childPath(parent: String, name: String): String = if (parent.isEmpty()) name else "$parent/$name"

/** Whether [path] is [folder] or somewhere inside it. Everything is inside the top level. */
fun isWithin(path: String, folder: String): Boolean = folder.isEmpty() || path == folder || path.startsWith("$folder/")

/** [path] and every folder it is in, outermost first. */
fun ancestorsOf(path: String): List<String> {
    if (path.isEmpty()) return emptyList()
    val names = path.split('/')
    return names.indices.map { names.subList(0, it + 1).joinToString("/") }
}

/** The folders directly inside [parent], by name. */
fun subfolders(all: Collection<String>, parent: String): List<String> =
    all.filter { it.isNotEmpty() && it != parent && parentOf(it) == parent }.sortedBy { nameOf(it).lowercase() }

/** Where [path] ends up when the folder [from] becomes [to]; paths outside [from] stay where they are. */
fun movedPath(path: String, from: String, to: String): String =
    if (isWithin(path, from)) to + path.removePrefix(from) else path

/** A name the user typed, ready to be a folder: trimmed, with "/" made a look-alike so it stays one name. */
fun cleanFolderName(name: String): String? = name.trim().replace('/', '∕').takeIf { it.isNotEmpty() }
