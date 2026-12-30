package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Only in the isolated instrumentation APK. Fixture review digests cannot
 * become an application's production approval provider or be uploaded.
 */
class Android18FlowTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val root get()=File(context.noBackupFilesDir,"android18-flow-diagnostic").also{
        check(it.exists()||it.mkdir())
    }
    private val representatives=listOf("kokoro:ef_dora","kitten-pico-es:elena:es","supertonic3:F1:es","magpie:0:es")
    private fun fixtureDigest(value:String)=MessageDigest.getInstance("SHA-256")
        .digest(("INSTRUMENTATION ONLY, NOT REVIEW: "+value).toByteArray())
        .joinToString(""){ "%02x".format(it.toInt() and 255) }
    private fun manifest():ReaderNeuralApprovedManifest.Compiled {
        assertEquals("org.tifloacosta.neural18diagnostic",context.packageName)
        assertTrue(Build.VERSION.SDK_INT>=28&&android.os.Process.is64Bit())
        // Actual application has no approvals; only the instrumented fixture
        // is passed directly to the factory/registry to exercise exact routes.
        assertTrue(ReaderNeuralApprovedManifest.production().voices.isEmpty())
        assertTrue(ReaderNeuralNativeAdapters.production().isEmpty())
        val records=ReaderNeuralAndroid18Scope.engines.associateWith{engine->
            ReaderNeuralAndroid18PublicApprovalFactory.Engine(
                fixtureDigest(engine+"runtime"),fixtureDigest(engine+"reading"),
                fixtureDigest(engine+"distribution"),
                if(engine=="magpie") (0..2).map{fixtureDigest(engine+"license"+it)} else emptyList())
        }
        val compiled=checkNotNull(ReaderNeuralApprovedManifest.compilePublic18(
            ReaderNeuralAndroid18PublicApprovalFactory.approvals(records)))
        assertEquals(86,compiled.voices.size)
        assertTrue(ReaderNeuralAndroid18Scope.exactIDs(compiled.voices.keys))
        return compiled
    }
    private fun installer(m:ReaderNeuralApprovedManifest.Compiled,allowNetwork:Boolean)=
        ReaderNeuralVoiceInstaller.fixture(root,m.voices,m.packages,transport=
            ReaderNeuralInstallCoordinator.Transfer{p,d,r,s,g->
                check(allowNetwork){"Network/transfer attempted during offline validation"}
                ReaderNeuralModelTransfer.transfer(p.source,p.artifact,d,r,s,g)
            })
    @Test fun downloadExactPackages() {
        val m=manifest()
        val routes=ReaderNeuralAndroid18RuntimeRegistry().adapters(m)
        assertEquals(86,routes.size)
        assertEquals(m.voices.keys,routes.map{it.runtime.choice.voice}.toSet())
        assertTrue(routes.all{it.runtime.offline && it.runtime.uses==ReaderNeuralReadingGate.Use.entries.toSet()})
        val install=installer(m,true)
        for(voice in representatives){
            val result=install.install(voice,{ReaderNeuralInstallCoordinator.Stop.CONTINUE}){_,_->}
            assertEquals("Install "+voice,ReaderNeuralVoiceInstaller.Outcome.INSTALLED,result)
            val lease=checkNotNull(install.acquireForReading(voice))
            install.release(lease)
            Log.i("NEURAL18_FLOW","EXACT_INSTALL_OK "+voice)
        }
    }
    /** A separate coverage run: all exact voices, shared packages, real native
     * synthesis of the selector's language-specific phrase. The prior four-engine
     * full book/WAV/DAISY diagnostic is retained, not repeated in this mode. */
    // Previous run 52725136713 (attempt 2, archive 18232367180, commit
    // 49e33194f4c5a530673c4dd172d2278f99cbb878) installed all 86 and
    // previewed exactly the first 46 sorted IDs before the Mandarin failure.
    // Pin both partitions to the recorded evidence; fail closed if the catalog changes.
    private fun catalogSelection(m:ReaderNeuralApprovedManifest.Compiled,resume:Boolean):List<String> {
        val all=m.voices.keys.sorted()
        if(!resume)return all
        fun digest(ids:List<String>)=MessageDigest.getInstance("SHA-256")
            .digest(ids.joinToString("\n").toByteArray(Charsets.UTF_8))
            .joinToString(""){ "%02x".format(it.toInt() and 255) }
        assertEquals(86,all.size)
        assertEquals("dc23fa3e6f2973c5bf766d9b433701891794fe2330bc63e21261cf383eba1ddd",digest(all.take(46)))
        val pending=all.drop(46)
        assertEquals(40,pending.size)
        assertEquals("kokoro:zf_xiaobei",pending.first())
        assertEquals("17a85a68bf32ef2295f055e6ca6978af77d7a420b099b2882cf3cb5c581b40c0",digest(pending))
        return pending
    }

    private fun checkMandarinPreviewPhonemes() {
        val p=ReaderNeuralKokoroChineseFrontend
        for((syllable,ipa) in mapOf("yī" to "i→","yīn" to "i→n","yíng" to "i↗ŋ",
            "yǐn" to "i↓n","yìng" to "i↘ŋ","yǎng" to "ja↓ŋ","yuè" to "ɥe↘",
            "yǔ" to "y↓","nǐ" to "ni↓","jūn" to "tɕy→n")) {
            assertEquals(syllable,ipa,p.syllableToIPA(syllable))
        }
        val text=checkNotNull(ReaderNeuralPreviewText.forVoice("kokoro:zf_xiaobei"))
        assertEquals("ʈʂɤ↘ ʂɨ↘ i→ twa↘n y↓ i→n ʂɨ↘ tʰi→ŋ. ʈʂu↘ ni↗n ɥe↘ tu↗ y↗ kʰwai↘.",
            p.phonemes(text,p.createPlatformConverter()){false})
        Log.i("NEURAL18_FLOW","MANDARIN_PREVIEW_PHONEMES_OK")
    }

    @Test fun downloadEveryCatalogVoice()=downloadCatalogVoices(false)
    @Test fun downloadRemainingCatalogVoices()=downloadCatalogVoices(true)
    private fun downloadCatalogVoices(resume:Boolean) {
        val m=manifest()
        val selected=catalogSelection(m,resume)
        checkMandarinPreviewPhonemes()
        val install=installer(m,true)
        for(voice in selected){
            val result=install.install(voice,{ReaderNeuralInstallCoordinator.Stop.CONTINUE}){_,_->}
            assertEquals("Install "+voice,ReaderNeuralVoiceInstaller.Outcome.INSTALLED,result)
            val lease=checkNotNull(install.acquireForReading(voice)){"Exact package lease: "+voice}
            install.release(lease)
            Log.i("NEURAL18_FLOW","CATALOG_INSTALL_OK "+voice)
        }
        Log.i("NEURAL18_FLOW","CATALOG_INSTALL_COMPLETE_"+selected.size)
    }

    @Test fun previewEveryCatalogVoiceOffline()=previewCatalogVoicesOffline(false)
    @Test fun previewRemainingCatalogVoicesOffline()=previewCatalogVoicesOffline(true)
    private fun previewCatalogVoicesOffline(resume:Boolean) {
        assertNull((context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork)
        val m=manifest()
        val install=installer(m,false)
        val routes=ReaderNeuralAndroid18RuntimeRegistry().adapters(m)
        assertEquals(86,routes.size)
        assertEquals(m.voices.keys,routes.map{it.runtime.choice.voice}.toSet())
        val owner=ReaderNeuralRuntimeOwner(m.voices.mapValues{it.value.toSet()},routes,
            {c->install.acquireForReading(c.voice,c.packages)?.let{install.release(it);true}?:false},
            {c->install.acquireReadingAccess(c.voice,c.packages)},{install.releaseReadingAccess(it)})
        val selected=catalogSelection(m,resume)
        val failures=mutableListOf<String>()
        for(voice in selected){
            val choice=routes.single{it.runtime.choice.voice==voice}.runtime.choice
            val preview=ReaderNeuralLocalPreview().render(owner,choice){false}
            // Fail fast if an exclusive session is still leased; never attempt
            // another voice with an unreleased native resource. For ordinary
            // preview failures, retain evidence and continue the other voices.
            assertFalse("Session not released: "+voice,owner.hasSession)
            if(preview==null || ReaderNeuralAudioContract.validate(preview.wav)==null){
                failures.add(voice)
                Log.e("NEURAL18_FLOW","CATALOG_PREVIEW_FAILED "+voice)
            }else{
                Log.i("NEURAL18_FLOW","CATALOG_PREVIEW_OK "+voice+" duration="+preview.duration)
            }
        }
        assertTrue(ReaderNeuralApprovedManifest.production().voices.isEmpty())
        assertTrue("Offline native previews failed: "+failures.joinToString(),failures.isEmpty())
        Log.i("NEURAL18_FLOW","CATALOG_PREVIEW_COMPLETE_"+selected.size)
    }

    @Test fun readPreviewAndExportOffline()=runBlocking {
        assertNull((context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork)
        val m=manifest()
        val install=installer(m,false)
        val routes=ReaderNeuralAndroid18RuntimeRegistry().adapters(m)
        assertEquals(86,routes.size)
        val owner=ReaderNeuralRuntimeOwner(m.voices.mapValues{it.value.toSet()},routes,
            {c->install.acquireForReading(c.voice,c.packages)?.let{install.release(it);true}?:false},
            {c->install.acquireReadingAccess(c.voice,c.packages)},{install.releaseReadingAccess(it)})
        for(voice in representatives){
            val c=routes.single{it.runtime.choice.voice==voice}.runtime.choice
            val preview=checkNotNull(ReaderNeuralLocalPreview().render(owner,c){false})
            assertNotNull(ReaderNeuralAudioContract.validate(preview.wav))
            assertFalse(owner.hasSession)
            Log.i("NEURAL18_FLOW","OFFLINE_PREVIEW_OK "+voice+" duration="+preview.duration)
            val stored=ReaderNeuralSelection.Stored.Neural(c)
            val read=owner.start(stored,ReaderNeuralReadingGate.Use.READING) as ReaderNeuralRuntimeOwner.Start.Started
            try {
                for(part in listOf("Hola, esta es una prueba.","Seguimos con la lectura.")){
                    assertNotNull(ReaderNeuralAudioContract.validate(owner.render(read.id,part){false}))
                }
            } finally { assertTrue(owner.close(read.id)) }
            Log.i("NEURAL18_FLOW","OFFLINE_READING_OK "+voice)
            for(format in listOf(ReaderNeuralExport.Format.WAV,ReaderNeuralExport.Format.DAISY)){
                val use=if(format==ReaderNeuralExport.Format.DAISY)ReaderNeuralReadingGate.Use.DAISY else ReaderNeuralReadingGate.Use.AUDIO
                val opened=owner.start(stored,use) as ReaderNeuralRuntimeOwner.Start.Started
                var output:File?=null
                try {
                    val file=ReaderNeuralExport.generate(context,"Hola, esta es una prueba.","Diagnóstico",voice,format,opened.limit,{_,_->}){
                        owner.render(opened.id,it){false}
                    }
                    output=file
                    assertTrue(file.length()>44)
                    if(format==ReaderNeuralExport.Format.WAV) {
                        assertNotNull(ReaderNeuralAudioContract.validate(file.readBytes()))
                    }else ZipFile(file).use{zip->
                        for(name in listOf("book.opf","book.xml","book.ncx","sync.smil","audio0001.mp3"))
                            assertTrue("Missing DAISY entry "+name,(zip.getEntry(name)?.size?:0)>0)
                    }
                } finally {
                    try{assertTrue(owner.close(opened.id))}finally{output?.delete()}
                }
                Log.i("NEURAL18_FLOW","OFFLINE_"+format.name+"_OK "+voice)
            }
            assertFalse(owner.hasSession)
        }
        assertTrue(ReaderNeuralApprovedManifest.production().voices.isEmpty())
        Log.i("NEURAL18_FLOW","OFFLINE_FLOW_COMPLETE_4")
        Unit
    }
}

