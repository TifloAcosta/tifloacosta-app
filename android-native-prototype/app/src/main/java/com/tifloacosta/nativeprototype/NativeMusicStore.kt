package com.tifloacosta.nativeprototype

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Separate from reader data. All operations run on a background dispatcher. */
internal class NativeMusicStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext, "native-music-v1.db", null, 2
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE tracks (
            id TEXT PRIMARY KEY NOT NULL, uri TEXT NOT NULL UNIQUE,
            file_name TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL,
            album TEXT NOT NULL, duration_ms INTEGER NOT NULL,
            sha256 TEXT NOT NULL, favorite INTEGER NOT NULL
        )""")
        createCollections(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 1 && newVersion == 2) createCollections(db)
        else error("Unsupported music database migration: $oldVersion to $newVersion")
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    private fun createCollections(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE playlists (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE playlist_tracks (playlist_id TEXT NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, position INTEGER NOT NULL, PRIMARY KEY (playlist_id, position))")
        db.execSQL("CREATE TABLE history (track_id TEXT PRIMARY KEY NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, played_at INTEGER NOT NULL, play_count INTEGER NOT NULL)")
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

    fun createPlaylist(name: String): String {
        require(name.isNotBlank())
        val id = java.util.UUID.randomUUID().toString()
        writableDatabase.insertOrThrow("playlists", null, ContentValues().apply {
            put("id", id)
            put("name", name.trim())
        })
        return id
    }

    fun playlists(): List<Pair<String, String>> =
        readableDatabase.query("playlists", arrayOf("id", "name"), null, null, null, null, "name COLLATE NOCASE, id").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0) to cursor.getString(1)) }
        }

    fun playlistTrackIds(id: String): List<String> =
        readableDatabase.query("playlist_tracks", arrayOf("track_id"), "playlist_id = ?", arrayOf(id),
            null, null, "position").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    fun replacePlaylist(id: String, trackIds: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            check(db.query("playlists", arrayOf("id"), "id = ?", arrayOf(id), null, null, null).use { it.moveToFirst() })
            db.delete("playlist_tracks", "playlist_id = ?", arrayOf(id))
            trackIds.forEachIndexed { index, track ->
                db.insertOrThrow("playlist_tracks", null, ContentValues().apply {
                    put("playlist_id", id)
                    put("track_id", track)
                    put("position", index)
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun removePlaylist(id: String): Boolean =
        writableDatabase.delete("playlists", "id = ?", arrayOf(id)) == 1

    fun recordPlayback(id: String, playedAt: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO history(track_id, played_at, play_count) VALUES (?, ?, 0)", arrayOf<Any>(id, playedAt))
            db.execSQL("UPDATE history SET played_at = ?, play_count = play_count + 1 WHERE track_id = ?", arrayOf<Any>(playedAt, id))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun recentTrackIds(): List<String> =
        readableDatabase.query("history", arrayOf("track_id"), null, null, null, null, "played_at DESC, track_id").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    /** Removes the catalogue record only; never deletes the source document. */
    fun remove(id: String): Boolean =
        writableDatabase.delete("tracks", "id = ?", arrayOf(id)) == 1
}
