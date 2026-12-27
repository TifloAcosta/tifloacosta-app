package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.net.URI
import java.io.File

class NativeLinkDownloadsTest {
    private fun rejects(raw: String, reason: DownloadProblem) {
        try { NativeLinkLogic.target(raw); fail("Accepted invalid link") }
        catch(e: DownloadException) { assertEquals(reason,e.problem) }
    }
    @Test fun directAndPublicDriveTargets() {
        val direct=NativeLinkLogic.target("https://example.org/a%20b.pdf?x=1#fragment")
        assertEquals("https://example.org/a%20b.pdf?x=1",direct.transfer.toString())
        assertEquals("a b.pdf",direct.suggestedName)
        val drive=NativeLinkLogic.target("https://drive.google.com/file/d/id_123/view?resourcekey=0-test")
        assertEquals("id_123",drive.driveId)
        assertEquals("0-test",NativeLinkLogic.query(drive.transfer)["resourcekey"])
        assertEquals("0-test",NativeLinkLogic.query(NativeLinkLogic.alternate(drive)!!)["resourcekey"])
        assertEquals("id_123",NativeLinkLogic.target("https://drive.google.com/open?id=id_123").driveId)
        assertEquals(drive.transfer,NativeLinkLogic.target("https://www.drive.google.com/file/d/id_123/view?resourcekey=0-test").transfer)
        val docs=NativeLinkLogic.target("https://docs.google.com/document/d/doc_123/edit")
        assertEquals("https://docs.google.com/document/d/doc_123/export?format=pdf",docs.transfer.toString())
        assertTrue(docs.google)
    }
    @Test fun refusesFoldersVideoSitesAndUnsafeSyntax() {
        rejects("https://drive.google.com/drive/folders/123",DownloadProblem.FOLDER)
        rejects("https://youtu.be/123",DownloadProblem.YOUTUBE)
        rejects("https://www.youtube.com/watch?v=123",DownloadProblem.YOUTUBE)
        rejects("http://example.org/file",DownloadProblem.INVALID)
        rejects("https://user@example.org/file",DownloadProblem.INVALID)
        rejects("https://localhost/file",DownloadProblem.UNSAFE)
        rejects("https://example.org:8080/file",DownloadProblem.INVALID)
    }
    @Test fun htmlAccessAndByteLimits() {
        val t=NativeLinkLogic.target("https://example.org/article")
        assertEquals(DownloadProblem.WEB_PAGE,NativeLinkLogic.metadataProblem(t,200,"text/html","",100))
        assertNull(NativeLinkLogic.metadataProblem(t,200,"text/html","attachment; filename=page.html",100))
        assertEquals(DownloadProblem.TOO_LARGE,NativeLinkLogic.metadataProblem(t,200,"application/pdf","",NativeLinkLogic.LIMIT+1))
        assertNull(NativeLinkLogic.metadataProblem(t,200,"application/pdf","",NativeLinkLogic.LIMIT))
        assertEquals(DownloadProblem.EMPTY,NativeLinkLogic.metadataProblem(t,200,"application/pdf","",0))
        assertEquals(DownloadProblem.DENIED,NativeLinkLogic.metadataProblem(t,403,"text/html","",null))
        assertEquals(DownloadProblem.HTTP,NativeLinkLogic.metadataProblem(t,206,"application/pdf","",10))
        assertEquals("Libro á.pdf",NativeLinkLogic.filename("download","application/pdf","attachment; filename*=UTF-8''Libro%20%C3%A1.pdf"))
        assertEquals("safe.pdf",NativeLinkLogic.filename("../../safe.pdf","application/pdf"))
        assertEquals("archivo.pdf",NativeLinkLogic.filename("..","application/pdf"))
        assertTrue(NativeLinkLogic.filename("á".repeat(300)+".pdf","application/pdf").toByteArray().size<=180)
    }
    @Test fun driveConfirmRequiresOfficialHostAndMatchingFile() {
        val t=NativeLinkLogic.target("https://drive.google.com/file/d/file_1/view?resourcekey=key")
        val page=t.transfer
        fun form(host: String,id: String,extra: String="")=
            """<form action="https://$host/download" method="get"><input type="hidden" name="id" value="$id"><input type="hidden" name="confirm" value="t">$extra</form>"""
        val result=NativeLinkLogic.confirmation(t,page,form("drive.usercontent.google.com","file_1"))
        assertNotNull(result)
        assertEquals("key",NativeLinkLogic.query(result!!)["resourcekey"])
        assertNull(NativeLinkLogic.confirmation(t,page,form("evil.example.org","file_1")))
        assertNull(NativeLinkLogic.confirmation(t,page,form("drive.usercontent.google.com","other")))
        assertNull(NativeLinkLogic.confirmation(t,page,form("drive.usercontent.google.com","file_1","<input type='hidden' name='token' value='secret'>")))
        try { NativeLinkLogic.redirect(t,URI("https://accounts.google.com/login")); fail("Accepted login redirect") }
        catch(e: DownloadException) { assertEquals(DownloadProblem.DENIED,e.problem) }
    }
    @Test fun sixLanguagesCoverAllErrors() {
        for(language in listOf("es","en","pt","fr","it","de"))
            for(problem in DownloadProblem.entries)
                assertTrue(NativeManagedDownloadText.get(language,problem.name).isNotBlank())
    }
    @Test fun downloadKindLabelsDependOnValidatedTarget() {
        assertEquals("https",NativeLinkLogic.typeKey(NativeLinkLogic.target("https://example.org/a.pdf")))
        assertEquals("driveFile",NativeLinkLogic.typeKey(NativeLinkLogic.target("https://drive.google.com/file/d/file_1/view")))
        assertEquals("googlePdf",NativeLinkLogic.typeKey(NativeLinkLogic.target("https://docs.google.com/document/d/doc_1/edit")))
        for(language in listOf("es","en","pt","fr","it","de"))
            for(key in listOf("https","driveFile","googlePdf","instructions","copyExplanation","deleteSucceededCount","deleteFailedCount"))
                assertTrue(NativeManagedDownloadText.get(language,key).isNotBlank())
    }

    @Test fun librarySortsAlphabeticallyWithoutMergingIdenticalNames() {
        val zero=NativeStoredDownload("0",File("/tmp/0/Zeta.pdf"))
        val first=NativeStoredDownload("1",File("/tmp/1/Ábaco.pdf"))
        val second=NativeStoredDownload("2",File("/tmp/2/Berta.pdf"))
        val third=NativeStoredDownload("3",File("/tmp/3/Ábaco.pdf"))
        val entries=listOf(zero,third,second,first)
        val sorted=NativeLinkLogic.sortedDownloads(entries,"es")
        assertEquals(listOf(first,third,second,zero),sorted)
        assertEquals(entries.toSet(),sorted.toSet())
    }
}

