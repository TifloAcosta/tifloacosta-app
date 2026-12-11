package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeMusicLibraryTest {
    @Test fun insertionOrderPreservesInputAndTitleOrderIsIndependent() {
        val one=NativeMusicTrack(id="a",uri="content://a",fileName="z.mp3",title="Z")
        val two=NativeMusicTrack(id="b",uri="content://b",fileName="a.mp3",title="A")
        assertEquals(listOf(one,two),NativeMusicLibrary.sorted(listOf(one,two),"added"))
        assertEquals(listOf(two,one),NativeMusicLibrary.sorted(listOf(one,two),"song"))
    }

    @Test fun collectionResumeAndCopyRemovalContracts() {
        fun source(name:String):String {
            val relative="src/main/java/com/tifloacosta/nativeprototype/"+name
            return requireNotNull(listOf(java.io.File(relative),java.io.File("app",relative),java.io.File("android-native-prototype/app",relative)).firstOrNull{it.isFile}).readText()
        }
        val playback=source("NativeStreamPlaybackService.kt")
        assertTrue(playback.contains("musicCollectionPrefix(musicCollection)"))
        assertTrue(playback.contains("persistedMusicCollection != musicCollection"))
        assertTrue(playback.contains("restored.restore(resume.queue,available.toSet())"))
        val screen=source("NativeMusicScreen.kt")
        assertTrue(screen.contains("collection=collectionKey"))
        assertTrue(screen.contains("resumeMusic(context,collectionKey,visible.map { it.id })"))
        assertTrue(screen.contains("store.playlistTrackIds(listId)==original"))
        assertTrue(screen.contains("original.filterIndexed { index,_ -> index !in positions }"))
        assertTrue(screen.contains("NativeMusicOwnedFiles.removeSelected(context,ids)"))
        val copy=source("NativeMusicOwnedFiles.kt").substringAfter("fun removeSelected(").substringBefore("fun validBaseName(")
        assertTrue(copy.contains("Uri.parse(track.uri).path!=owned.absolutePath"))
        assertTrue(copy.contains("other.id!=id && file(context,other)==owned"))
        assertTrue(copy.indexOf("store.remove(id)") < copy.indexOf("owned.delete()"))
        assertFalse(copy.contains("deleteRecursively"))
    }

    @Test fun bulkRemovalIsScopedAndDoesNotDeleteFiles() {
        fun source(name: String): String {
            val relative = "src/main/java/com/tifloacosta/nativeprototype/" + name
            val file = listOf(java.io.File(relative),java.io.File("app",relative),java.io.File("android-native-prototype/app",relative)).firstOrNull { it.isFile }
            return requireNotNull(file).readText()
        }
        val store = source("NativeMusicStore.kt")
        val methods = store.substringAfter("fun removeSelected(ids:").substringBefore("/** Removes the catalogue record only")
        assertTrue(methods.contains("db.delete(\"tracks\", \"id = ?\", arrayOf(id))"))
        assertTrue(methods.contains("db.delete(\"folder_tracks\", \"folder_id = ? AND track_id = ?\", arrayOf(folderId,id))"))
        assertEquals(2,Regex("db.beginTransaction\\(\\)").findAll(methods).count())
        assertFalse(methods.contains("File("))
        val screen = source("NativeMusicScreen.kt")
        assertTrue(screen.contains("role=Role.Checkbox"))
        assertTrue(screen.contains("bulkRemoval=group to selectedIds"))
        assertTrue(screen.contains("bulkRemoval=null to selectedIds"))
        assertTrue(screen.contains("title={Text(label+\": \"+ids.size)}"))
        assertTrue(screen.contains("NativeStreamPlaybackService.state.value.musicId.isNotBlank()"))
        assertTrue(screen.contains("store.removeSelectedFromFolder(folderId,ids)"))
    }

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
