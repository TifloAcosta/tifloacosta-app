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

    fun albums(tracks: List<NativeMusicTrack>): Map<String, List<NativeMusicTrack>> =
        tracks.groupBy { it.album.trim() }

    fun artists(tracks: List<NativeMusicTrack>): Map<String, List<NativeMusicTrack>> =
        tracks.groupBy { it.artist.trim() }
}
