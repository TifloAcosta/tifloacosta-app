package com.tifloacosta.nativeprototype

import java.util.UUID
import java.util.Locale

/** Independent music records. The source URI is never changed by metadata edits. */
internal data class NativeMusicTrack(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val fileName: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0,
    val sha256: String = "",
    val favorite: Boolean = false
)

internal object NativeMusicLibrary {
    /** Hash matches are suggestions only: never silently remove or merge recordings. */
    fun duplicates(track: NativeMusicTrack, existing: List<NativeMusicTrack>): List<NativeMusicTrack> =
        existing.filter { it.id != track.id && (it.uri == track.uri ||
            (track.sha256.isNotBlank() && track.sha256.equals(it.sha256, ignoreCase = true))) }

    fun edit(track: NativeMusicTrack, title: String, artist: String, album: String): NativeMusicTrack =
        track.copy(title = title.trim().ifBlank { track.fileName }, artist = artist.trim(), album = album.trim())

    fun search(tracks: List<NativeMusicTrack>, query: String): List<NativeMusicTrack> {
        val terms = query.lowercase(Locale.ROOT).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return tracks.filter { track ->
            val text = listOf(track.title, track.artist, track.album, track.fileName).joinToString(" ").lowercase(Locale.ROOT)
            terms.all { text.contains(it) }
        }
    }

    fun sorted(tracks: List<NativeMusicTrack>, field: String): List<NativeMusicTrack> {
        // The store returns rows in insertion order; filtering preserves it.
        if (field == "added") return tracks.toList()
        val fallback = compareBy<NativeMusicTrack> { it.title.lowercase(Locale.ROOT) }.thenBy { it.id }
        val comparator = when (field) {
            "artist" -> compareBy<NativeMusicTrack> { it.artist.lowercase(Locale.ROOT) }.then(fallback)
            "album" -> compareBy<NativeMusicTrack> { it.album.lowercase(Locale.ROOT) }.then(fallback)
            "fileName" -> compareBy<NativeMusicTrack> { it.fileName.lowercase(Locale.ROOT) }.then(fallback)
            "duration" -> compareBy<NativeMusicTrack> { it.durationMs }.then(fallback)
            else -> fallback
        }
        return tracks.sortedWith(comparator)
    }

    fun smartFolders(all: List<NativeMusicTrack>, visible: List<NativeMusicTrack>, played: Set<String>): Map<String, List<NativeMusicTrack>> {
        val hashes = all.filter { it.sha256.isNotBlank() }.groupingBy { it.sha256.lowercase(Locale.ROOT) }.eachCount()
        return linkedMapOf(
            "unplayed" to visible.filter { it.id !in played },
            "missing" to visible.filter { it.artist.isBlank() || it.album.isBlank() },
            "duplicates" to visible.filter { it.sha256.isNotBlank() && (hashes[it.sha256.lowercase(Locale.ROOT)] ?: 0) > 1 },
            "favorites" to visible.filter { it.favorite }
        )
    }

    fun albums(tracks: List<NativeMusicTrack>): Map<String, List<NativeMusicTrack>> =
        tracks.groupBy { it.album.trim() }

    fun artists(tracks: List<NativeMusicTrack>): Map<String, List<NativeMusicTrack>> =
        tracks.groupBy { it.artist.trim() }
}
