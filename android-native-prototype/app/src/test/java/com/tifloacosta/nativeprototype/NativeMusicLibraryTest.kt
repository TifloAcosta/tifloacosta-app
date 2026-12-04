package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeMusicLibraryTest {
    private val first = NativeMusicTrack(id = "a", uri = "content://music/a", fileName = "song.mp3",
        title = "Song", artist = "Artist", album = "Album", sha256 = "abc")

    @Test fun editPreservesIdentityAndSource() {
        val edited = NativeMusicLibrary.edit(first, " New title ", " Other artist ", "")
        assertEquals(first.id, edited.id)
        assertEquals(first.uri, edited.uri)
        assertEquals(first.sha256, edited.sha256)
        assertEquals(first.fileName, edited.fileName)
        assertEquals("New title", edited.title)
        assertEquals("Other artist", edited.artist)
        assertEquals(first.fileName, NativeMusicLibrary.edit(first, "", "", "").title)
    }

    @Test fun duplicatesNeverIncludeSelfOrBlankHashes() {
        val same = first.copy(id = "b", uri = "content://music/b", sha256 = "ABC")
        val unrelated = first.copy(id = "c", uri = "content://music/c", sha256 = "")
        assertEquals(listOf(same), NativeMusicLibrary.duplicates(first, listOf(first, same, unrelated)))
        assertTrue(NativeMusicLibrary.duplicates(unrelated, listOf(first.copy(sha256 = ""))).isEmpty())
    }

    @Test fun searchAndGroupsPreserveRecords() {
        val second = first.copy(id = "b", title = "Another", album = "Other", fileName = "another.mp3")
        val tracks = listOf(first, second)
        assertEquals(listOf(first), NativeMusicLibrary.search(tracks, "ARTIST Album"))
        assertEquals(tracks, NativeMusicLibrary.artists(tracks).getValue("Artist"))
        assertEquals(2, NativeMusicLibrary.albums(tracks).size)
    }
}
