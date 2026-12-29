package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeMusicSmartFoldersTest {
    private val first = NativeMusicTrack(id="a",uri="content://a",fileName="a.mp3",title="Canción Azul",artist="Beyoncé")
    private val second = NativeMusicTrack(id="b",uri="content://b",fileName="b.mp3",title="Canción Verde",artist="Otro")
    private val tracks = listOf(first,second)

    @Test fun textRulesAreAccentInsensitiveAndPreserveVisibleOrder() {
        val title = NativeMusicSmartFolders.create("Canciones",NativeMusicSmartRule.TITLE,"cancion")
        assertEquals(listOf(second,first), NativeMusicSmartFolders.matching(title,tracks.reversed(),emptyMap()))
        val artist = NativeMusicSmartFolders.create("Artista",NativeMusicSmartRule.ARTIST,"BEYONCE")
        assertEquals(listOf(first),NativeMusicSmartFolders.matching(artist,tracks,emptyMap()))
    }

    @Test fun countRulesUseActualHistoryAndZeroForUnplayed() {
        val folder = NativeMusicSmartFolders.create("Habituales",NativeMusicSmartRule.PLAY_COUNT,"2")
        assertEquals(listOf(second),NativeMusicSmartFolders.matching(folder,tracks,mapOf("a" to 1L,"b" to 3L)))
        assertEquals(tracks,NativeMusicSmartFolders.matching(folder.copy(value="0"),tracks,emptyMap()))
    }

    @Test fun malformedRulesCannotMatchAllAndKeysAreDistinctFromBuiltIns() {
        for (invalid in listOf("-1","1.5","", "9999999999999999999999")) {
            assertFalse(NativeMusicSmartFolders.valid("Nombre",NativeMusicSmartRule.PLAY_COUNT,invalid))
        }
        assertFalse(NativeMusicSmartFolders.valid(" ",NativeMusicSmartRule.TITLE,"a"))
        val folder = NativeMusicSmartFolders.create(" Normal ",NativeMusicSmartRule.TITLE," azul ")
        assertTrue(folder.key.startsWith("custom:"))
        assertEquals("Normal",folder.name)
        assertEquals("azul",folder.value)
        assertNotEquals(folder.key,NativeMusicSmartFolders.create("Normal",NativeMusicSmartRule.TITLE,"azul").key)
    }

    @Test fun controlsHaveLocalizedLabels() {
        for (language in listOf("es","en","fr","de","it","pt")) {
            for (key in listOf("name","create","rule","value","remove","keep","TITLE","ARTIST","PLAY_COUNT"))
                assertTrue(NativeMusicSmartFolders.text(language,key).isNotBlank())
        }
    }
}
