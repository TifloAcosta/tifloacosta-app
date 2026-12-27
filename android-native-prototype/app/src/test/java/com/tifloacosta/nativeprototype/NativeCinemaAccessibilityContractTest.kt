package com.tifloacosta.nativeprototype

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source-level regression guards; actual TalkBack behavior requires a device test. */
class NativeCinemaAccessibilityContractTest {
    private fun source(name: String) =
        File("src/main/java/com/tifloacosta/nativeprototype/$name").readText()

    @Test fun privateCinemaImportsAreBoundedAndOriginalsRemainUntouched() {
        val store=source("NativeCinemaPersonal.kt")
        val screen=source("NativeCinemaPersonalScreen.kt")
        val playback=source("NativeStreamPlaybackService.kt")
        assertTrue(store.contains("require(uri.scheme==\"content\")"))
        assertTrue(store.contains("size<=maximum"))
        assertTrue(store.contains("size==info.second"))
        assertTrue(store.contains("ensureActive()"))
        assertTrue(store.contains("temporary.renameTo(destination)"))
        assertTrue(store.contains("finally{NativeTemporaryCache.release(temporary)}"))
        assertTrue(store.contains("it.digest==hash&&it.size==size"))
        assertTrue(store.contains("it.canonicalFile==it.absoluteFile"))
        assertTrue(store.contains("items=s.items.map{if(it.folder==id)it.copy(folder=null)else it}"))
        assertFalse(store.contains("deleteRecursively"))
        assertFalse(store.contains("resolver.delete("))
        assertTrue(playback.contains("NativeCinemaPersonal.position(this,"))
        assertTrue(playback.contains("NativeCinemaPersonal.savePosition(this,"))
        assertTrue(playback.contains("candidate.setDataSource(file.absolutePath)"))
        assertTrue(screen.contains("ActivityResultContracts.OpenMultipleDocuments()"))
        assertTrue(screen.contains("ActivityResultContracts.OpenDocumentTree()"))
        assertTrue(screen.contains("removing=visible.map{it.id}.toSet()"))
        assertTrue(screen.contains("NativeCinemaPersonal.remove(c,ids)"))
        assertEquals(6,listOf("es","en","fr","de","it","pt").map{nativeCinemaPersonalText(it,1)}.toSet().size)
    }

    @Test fun individualProviderDownloadsAndDocumentPlaybackStayPrivate() {
        val store=source("NativeCinemaPersonal.kt")
        val screen=source("NativeCinemaScreen.kt")
        val personal=source("NativeCinemaPersonalScreen.kt")
        val playback=source("NativeStreamPlaybackService.kt")
        assertTrue(store.contains("c.noBackupFilesDir"))
        assertTrue(store.contains("downloadLock.tryLock()"))
        assertTrue(store.contains("NativeAudiocinemateca.mediaUrl(part.url)==part.url"))
        assertTrue(store.contains("conn.instanceFollowRedirects=false"))
        assertTrue(store.contains("require(size==sizeExpected)"))
        assertTrue(store.contains("finally{conn.disconnect()}"))
        assertTrue(store.contains("finally{NativeTemporaryCache.release(temporary)}"))
        assertTrue(store.contains("conn.setRequestProperty(\"If-Range\",validator)"))
        assertTrue(store.contains("code==206 && conn.getHeaderField(\"ETag\")==validator"))
        assertTrue(store.contains("retries>=2||validator==null"))
        assertTrue(store.contains("temporary.length()!=size"))
        assertTrue(screen.contains("download(part,false)"))
        assertTrue(screen.contains("download(part,true)"))
        assertTrue(personal.contains("offlineOnly||it.providerKey==null"))
        assertTrue(personal.contains("ActivityResultContracts.OpenDocument()"))
        assertTrue(playback.contains("startPersonalDocumentCinema"))
        assertTrue(playback.contains("personal-document:"))
        assertTrue(playback.contains("candidate.setDataSource(applicationContext, requireNotNull(localVideo))"))
    }

    @Test fun tapeDownloadOnlyUsesUniqueOfficialSoundtrackLink() {
        val link="https://tapeterritory.com/restored-audio/example.described.m4a?v=123"
        val anchor="<a href=\"$link\">Download the soundtrack</a>"
        assertEquals(link,NativeCinemaInternational.tapeSoundtrack(anchor+anchor))
        assertNull(NativeCinemaInternational.tapeSoundtrack(anchor.replace("tapeterritory.com","other.example")))
        assertNull(NativeCinemaInternational.tapeSoundtrack(anchor.replace(".described.m4a",".m3u8")))
        assertNull(NativeCinemaInternational.tapeSoundtrack(anchor+anchor.replace("example.described","other.described")))
        val store=source("NativeCinemaPersonal.kt")
        assertTrue(store.contains("downloadProvider(c,url,key,work.title.take(250),\"m4a\",null,"))
        assertTrue(store.contains("if(account!=null)conn.setRequestProperty(\"Authorization\""))
    }

    @Test fun staleCleanupPreservesActiveRecentAndCompletedFiles() {
        val root=java.nio.file.Files.createTempDirectory("tiflo-cleanup-test").toFile()
        val now=System.currentTimeMillis()
        val day=NativeTemporaryCache.dayMillis
        fun file(name:String,bytes:Int,age:Long):File = File(root,name).apply {
            writeBytes(ByteArray(bytes));assertTrue(setLastModified(now-age))
        }
        val old=file("tiflo-audio-123.m4a",12,8*day)
        val active=file("tiflo-audio-124.m4a",15,8*day)
        val recent=file("tiflo-audio-125.m4a",20,day/2)
        val completed=file("tiflo-daisy-123.zip",30,8*day)
        val unknown=file("private-book.pdf",40,8*day)
        val candidates=listOf(root to Regex("tiflo-audio-[0-9]+[.]m4a"))
        NativeTemporaryCache.claim(active)
        try {
            val inspection=NativeTemporaryCache.scanDirectories(candidates,false,day,now)
            assertEquals(12L,inspection.remaining);assertTrue(inspection.skipped);assertTrue(old.exists())
            val result=NativeTemporaryCache.scanDirectories(candidates,true,day,now)
            assertEquals(12L,result.removed);assertFalse(old.exists())
            assertTrue(active.exists());assertTrue(recent.exists());assertTrue(completed.exists());assertTrue(unknown.exists())
            assertEquals(0L,result.remaining)
            assertFalse(NativeTemporaryCache.oldEnough(now+1,now,day))
        } finally {NativeTemporaryCache.release(active);root.deleteRecursively()}
    }

    @Test fun automaticCleanupIsOptInAndProtectsWorkOwners() {
        val cleanup=source("NativeTemporaryCache.kt")
        assertTrue(cleanup.contains("getBoolean(\"enabled\",false)"))
        assertTrue(cleanup.contains("scan(c,true,7*dayMillis,now)"))
        assertTrue(cleanup.contains("file.absolutePath in active"))
        assertTrue(cleanup.contains("file.canonicalFile!=file.absoluteFile"))
        assertFalse(cleanup.contains("deleteRecursively"))
        assertTrue(source("NativePrototypeActivity.kt").contains("NativeTemporaryCache.automaticIfDue(applicationContext)"))
        assertTrue(source("NativeGeminiAudioExport.kt").contains("NativeTemporaryCache.release(file)"))
        assertTrue(source("NativeReaderPlaybackService.kt").contains("NativeTemporaryCache.release(geminiAudioFile)"))
        val daisy=source("NativeGeminiDaisyExport.kt")
        assertTrue(daisy.contains("NativeTemporaryCache.create(context.cacheDir,\"tiflo-daisy-\", \".zip.part\")"))
        assertTrue(daisy.indexOf("NativeDaisyPackageVerifier.validateFile(file)")<daisy.indexOf("file.renameTo(completed)"))
        assertTrue(daisy.contains("NativeTemporaryCache.release(file)"))
        assertTrue(cleanup.contains("daisy-[0-9]+[.]zip[.]part"))
        assertTrue(source("NativeSecondaryScreens.kt").contains("index.remaining+value.remaining+publicMedia.remaining"))
        val multimedia=source("MediaCatalog.kt")
        assertTrue(multimedia.contains("FILE_CACHE = \"native-prototype-media.json\""))
        assertTrue(multimedia.contains("cacheLock.tryLock()"))
        assertTrue(multimedia.contains("cacheLock.lock()"))
        assertTrue(multimedia.contains("file.canonicalFile != file.absoluteFile"))
        assertTrue(multimedia.contains("finally { cacheLock.unlock() }"))
    }

    @Test fun catalogueCanRefreshWithoutSearchTerms() {
        val screen = source("NativeCinemaScreen.kt")
        assertTrue(screen.contains("if (job != null || (!refresh && !browseFolders && query.isBlank())) return"))
        assertTrue(screen.contains("OutlinedButton(onClick={ search(true) },enabled=job==null && (!globalSearch || query.isNotBlank()),"))
        assertTrue(screen.contains("phrase.isBlank() -> if (partial || stale)"))
        val index = source("NativeCinemaIndex.kt")
        assertTrue(index.contains("if (!refresh && previous != null"))
        assertTrue(index.contains("old.copy(stale = true)"))
    }

    @Test fun globalSearchUsesOnlyNativeCataloguesAndRespectsLanguage() {
        fun ids(lang: String) = NativeCinemaDirectory.searchable(lang).map { it.id }.toSet()
        assertEquals(setOf("audesc-es", "audesc-latino", "tape-territory", "movies-for-the-blind", "arte"), ids("allLanguages"))
        assertEquals(setOf("audesc-es", "audesc-latino"), ids("spanish"))
        assertEquals(setOf("audesc-es"), ids("spain"))
        assertEquals(setOf("audesc-latino"), ids("latino"))
        assertEquals(setOf("tape-territory", "movies-for-the-blind"), ids("english"))
        assertEquals(setOf("arte"), ids("french"))
        assertTrue(ids("italian").isEmpty())
        assertFalse("audiocinemateca" in ids("allLanguages"))
    }

    @Test fun discoveryDirectoriesUseOfficialHttpsAndLabelsInSixLanguages() {
        val directories = NativeCinemaDirectory.discovery
        assertEquals(5, directories.size)
        assertEquals(setOf("english","french","german","italian"), directories.map { it.first }.toSet())
        assertEquals(directories.size, directories.map { it.third }.toSet().size)
        for ((_,_,url) in directories) {
            val parsed = java.net.URI(url)
            assertEquals("https", parsed.scheme)
            assertNotNull(parsed.host)
            assertNull(parsed.userInfo)
        }
        for (locale in listOf("es","en","fr","de","it","pt")) {
            for (key in listOf("searchWorks","discovery","allLanguages","adLanguage","searchScope","discoveryInfo","freeFilms","noDiscovery")) {
                assertTrue(NativeCinemaText.get(locale,key).isNotBlank())
            }
        }
    }

    @Test fun cinemaActionsHaveExplicitAccessibleNames() {
        val screen = source("NativeCinemaScreen.kt")
        for (name in listOf("playLabel", "favoriteLabel", "actionLabel")) {
            assertTrue(screen.contains("contentDescription = $name"))
        }
        assertTrue(screen.contains("contentDescription = t(\"resume\")"))
        val transport = source("NativeStreamTransport.kt")
        assertTrue(transport.contains("contentDescription = playLabel"))
        assertTrue(transport.contains("contentDescription = stopLabel"))
        assertTrue(transport.contains("stateDescription = time"))
        assertTrue(transport.contains("onValueChange = { preview = it }"))
        assertTrue(transport.contains("onValueChangeFinished = {"))
        assertTrue(transport.contains("NativeStreamPlaybackService.seekCinema(context, stream.cinemaSession, it.toInt())"))
        assertTrue(transport.contains("stream.cinema && !stream.preparing && !stream.failed"))
    }

    @Test fun indexedFoldersPreserveIdsAndOnlyListDirectChildren() {
        val root = "root"
        val hits = listOf(
            NativeCinemaHit("audesc-es","a","A.mp3",listOf("Root"),false,listOf(root)),
            NativeCinemaHit("audesc-es","b","B.mp3",listOf("Root","Películas"),false,listOf(root,"films")),
            NativeCinemaHit("audesc-es","c","C.mp3",listOf("Root","Películas","Drama"),false,listOf(root,"films","drama")),
            NativeCinemaHit("audesc-es","d","D.mp3",listOf("Root","Películas"),false,listOf(root,"other")),
            NativeCinemaHit("audesc-es","e","E.mp3",listOf("Root","Películas"),false,listOf(root,"films")),
            NativeCinemaHit("audesc-es","invalid","Invalid.mp3",listOf("Root"),false,emptyList())
        )
        val top = nativeCinemaFolderListing(hits, emptyList())
        assertEquals(listOf("films","other"),top.folders.map { it.id })
        assertEquals(listOf("a"),top.titles.map { it.id })
        val films = nativeCinemaFolderListing(hits,listOf("films"))
        assertEquals(listOf("drama"),films.folders.map { it.id })
        assertEquals(listOf("b","e"),films.titles.map { it.id })
        assertEquals(listOf("c"),nativeCinemaFolderListing(hits,listOf("films","drama")).titles.map { it.id })
        assertTrue(nativeCinemaFolderListing(hits,listOf("not-a-folder")).titles.isEmpty())
    }

    @Test fun indexFreshnessIsRecheckedAtTheBoundary() {
        val generated = 1_000_000L
        val ttl = 12 * 3600 * 1000L
        assertTrue(nativeCinemaIndexIsFresh(generated,generated))
        assertTrue(nativeCinemaIndexIsFresh(generated,generated+ttl-1))
        assertFalse(nativeCinemaIndexIsFresh(generated,generated+ttl))
        assertFalse(nativeCinemaIndexIsFresh(generated,generated-1))
    }

    @Test fun publishedIndexRootCannotReplaceAnApprovedRoot() {
        val hit = NativeCinemaHit("audesc-es","sample-id","Film.mp3",listOf("Root"),false,listOf("approved-root"))
        val snapshot = NativeCinemaSnapshot(1_000L,listOf(hit),false)
        nativeCinemaRequireApprovedIndexRoot(snapshot,"approved-root")
        nativeCinemaRequireApprovedIndexRoot(snapshot,null) // metadata-only configuration
        assertTrue(runCatching {
            nativeCinemaRequireApprovedIndexRoot(snapshot,"different-root")
        }.exceptionOrNull() is NativeCinemaIndexRootMismatch)
        assertTrue(runCatching {
            nativeCinemaRequireApprovedIndexRoot(snapshot.copy(hits=emptyList()),"approved-root")
        }.exceptionOrNull() is NativeCinemaIndexRootMismatch)
        val index = source("NativeCinemaIndex.kt")
        assertTrue(index.indexOf("nativeCinemaRequireApprovedIndexRoot(result,approvedRoot)") <
            index.indexOf("atomic.startWrite()"))
        assertTrue(index.contains("nativeCinemaRequireApprovedIndexRoot(old,approvedRoot)"))
        assertTrue(index.contains("nativeCinemaIndexIsFresh(previous.second.generated,now)"))
        assertTrue(index.contains("connection.useCaches = false"))
    }

    @Test fun uncertainEmptyResultsAndRootMismatchAreLocalized() {
        for (key in listOf("indexRootMismatch","noConfirmedResults")) {
            val messages = listOf("es","en","fr","de","it","pt").map { NativeCinemaText.get(it,key) }
            assertEquals(6,messages.toSet().size)
            assertTrue(messages.all { it.isNotBlank() })
        }
        assertTrue(source("NativeCinemaScreen.kt").contains("hits.isEmpty() && internationalHits.isEmpty() && personalHits.isEmpty() -> t(if(partial || stale)"))
    }

    @Test fun storageCleanupUsesOnlyOwnedPublicIndexCacheAndSkipsActiveIndex() {
        val index = source("NativeCinemaIndex.kt")
        val cleanup = index.substringAfter("suspend fun manageCache(").substringBefore("private fun date(")
        assertTrue(cleanup.contains("diskLock.tryLock()"))
        assertTrue(cleanup.contains("finally { diskLock.unlock() }"))
        assertTrue(cleanup.contains("if (file.delete()) removed += bytes"))
        assertTrue(index.contains("java.io.File(context.cacheDir,\"cinema-index-v1-\$it.json\")"))
        assertTrue(index.contains("it.canonicalFile == it.absoluteFile"))
        assertFalse(cleanup.contains("deleteRecursively"))
        assertFalse(cleanup.contains("filesDir"))
        val load = index.substringAfter("suspend fun load(")
        assertTrue(load.contains("diskLock.lock()"))
        assertTrue(load.contains("finally { diskLock.unlock() }"))
        val settings = source("NativeSecondaryScreens.kt")
        assertTrue(settings.contains("\"storage\" -> NativeStorageCacheScreen(uiLanguage)"))
        assertTrue(settings.contains("NativeCinemaIndex.manageCache(context,clear)"))
        assertTrue(settings.contains("confirm=false;perform(true)"))
    }

    @Test fun savedCinemaRemovalIdentifiesTitleAndRequiresConfirmation() {
        val screen = source("NativeCinemaScreen.kt").substringAfter("private fun NativeCinemaSavedScreen(")
        assertTrue(screen.contains("onClick={pendingRemoval=entry}"))
        assertTrue(screen.contains("pendingRemoval?.let { entry ->"))
        assertTrue(screen.contains("text = { Text(entry.title) }"))
        assertTrue(screen.contains("confirmButton = { TextButton"))
        assertTrue(screen.contains("NativeCinemaSaved.remove(context,favorites,entry.key)"))
        assertFalse(screen.contains("onClick={NativeCinemaSaved.remove"))
    }

    @Test fun refreshConfirmationIsLocalized() {
        val messages = listOf("es","en","fr","de","it","pt").map {
            NativeCinemaText.get(it,"refreshed")
        }
        assertEquals(6, messages.toSet().size)
        assertTrue(messages.all { it.isNotBlank() })
    }
}
