package com.tifloacosta.nativeprototype

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Separate from reader data. All operations run on a background dispatcher. */
internal class NativeMusicStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext, "native-music-v1.db", null, 1
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE tracks (
            id TEXT PRIMARY KEY NOT NULL, uri TEXT NOT NULL UNIQUE,
            file_name TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL,
            album TEXT NOT NULL, duration_ms INTEGER NOT NULL,
            sha256 TEXT NOT NULL, favorite INTEGER NOT NULL
        )""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported music database migration: $oldVersion to $newVersion")
    }

    fun tracks(): List<NativeMusicTrack> = readableDatabase.query(
        "tracks", null, null, null, null, null, "title COLLATE NOCASE, id"
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(NativeMusicTrack(
                id = cursor.getString(cursor.getColumnIndexOrThrow("id")),
                uri = cursor.getString(cursor.getColumnIndexOrThrow("uri")),
                fileName = cursor.getString(cursor.getColumnIndexOrThrow("file_name")),
                title = cursor.getString(cursor.getColumnIndexOrThrow("title")),
                artist = cursor.getString(cursor.getColumnIndexOrThrow("artist")),
                album = cursor.getString(cursor.getColumnIndexOrThrow("album")),
                durationMs = cursor.getLong(cursor.getColumnIndexOrThrow("duration_ms")),
                sha256 = cursor.getString(cursor.getColumnIndexOrThrow("sha256")),
                favorite = cursor.getInt(cursor.getColumnIndexOrThrow("favorite")) != 0
            ))
        }
    }

    /** Reimporting the same URI preserves identity, edited metadata and favorites. */
    fun insert(track: NativeMusicTrack): Boolean {
        val values = ContentValues().apply {
            put("id", track.id)
            put("uri", track.uri)
            put("file_name", track.fileName)
            put("title", track.title)
            put("artist", track.artist)
            put("album", track.album)
            put("duration_ms", track.durationMs)
            put("sha256", track.sha256)
            put("favorite", if (track.favorite) 1 else 0)
        }
        return writableDatabase.insertWithOnConflict("tracks", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun editMetadata(id: String, title: String, artist: String, album: String): Boolean {
        val values = ContentValues().apply {
            put("title", title)
            put("artist", artist)
            put("album", album)
        }
        return writableDatabase.update("tracks", values, "id = ?", arrayOf(id)) == 1
    }

    fun favorite(id: String, enabled: Boolean): Boolean =
        writableDatabase.update("tracks", ContentValues().apply {
            put("favorite", if (enabled) 1 else 0)
        }, "id = ?", arrayOf(id)) == 1

    /** Removes the catalogue record only; never deletes the source document. */
    fun remove(id: String): Boolean =
        writableDatabase.delete("tracks", "id = ?", arrayOf(id)) == 1
}
