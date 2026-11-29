package dev.agentbrowser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.agentbrowser.bookmarks.ancestorsOf

/** Bookmarks, their folders, and saved logins. A null [name] gives an in-memory database for tests. */
class AppDatabase(context: Context, name: String? = "agentbrowser.db") :
    SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                folder TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                pinned_at INTEGER NOT NULL DEFAULT 0
            )""",
        )
        db.execSQL(CREATE_FOLDERS)
        db.execSQL(
            """CREATE TABLE logins (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                origin TEXT NOT NULL,
                username TEXT NOT NULL,
                password_enc TEXT NOT NULL,
                UNIQUE (origin, username)
            )""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Version 2: folders that exist without bookmarks in them, and bookmarks pinned to the start page.
            db.execSQL("ALTER TABLE bookmarks ADD COLUMN pinned_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL(CREATE_FOLDERS)
            val paths = db.rawQuery("SELECT DISTINCT folder FROM bookmarks", null).use { c ->
                buildSet { while (c.moveToNext()) addAll(ancestorsOf(c.getString(0))) }
            }
            paths.forEach { path ->
                db.insertWithOnConflict("folders", null, ContentValues().apply { put("path", path) }, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    private companion object {
        const val VERSION = 2
        const val CREATE_FOLDERS = "CREATE TABLE folders (path TEXT PRIMARY KEY)"
    }
}
