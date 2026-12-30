package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralLocalPreviewTest {
    private val choice=ReaderNeuralReadingGate.Choice("kitten-pico-es:elena:es",setOf("p"))
    private class Fixture(
        val choice:ReaderNeuralReadingGate.Choice,
        uses:Set<ReaderNeuralReadingGate.Use> = setOf(ReaderNeuralReadingGate.Use.PREVIEW),
        limit:Int=120
    ) {
        var installed=true
        var cancelled=false
        var cancelDuring=false
        var badAudio=false
        var partialOpen=false
        var closeFails=false
        val events=mutableListOf<String>()
        val adapter=ReaderNeuralRuntimeOwner.Adapter<Int,String>(
            ReaderNeuralReadingGate.Runtime(choice,uses,true),limit,
            {events.add("open");if(partialOpen)ReaderNeuralSession.OpenResult.FailedPartial("handle") else ReaderNeuralSession.OpenResult.Opened("handle")},
            {handle,text,stop->
                assertEquals("handle",handle)
                assertEquals(ReaderNeuralPreviewText.forVoice(choice.voice),text)
                events.add("render")
                if(cancelDuring){cancelled=true;check(stop())}
                if(badAudio)byteArrayOf(1,2,3) else {
                    val pcm=ReaderLocalPCM(100)
                    pcm.append(floatArrayOf(.25f,-.2f)){false}
                    pcm.finish{false}
                }
            },
            {events.add("close");if(closeFails)error("retry native close")})
        val owner=ReaderNeuralRuntimeOwner(mapOf(choice.voice to choice.packages),listOf(adapter),
            {installed},{events.add("acquire");1},{events.add("release")})
        val preview=ReaderNeuralLocalPreview()
        fun run(requested:ReaderNeuralReadingGate.Choice=choice)=preview.render(owner,requested){cancelled}
    }
    @Test fun all86HaveFixedShortSamples() {
        val scope=ReaderNeuralAndroid18Scope.voiceIDs
        assertEquals(86,scope.size)
        assertTrue(scope.all{ id->ReaderNeuralPreviewText.forVoice(id)?.let{it.isNotBlank()&&it.length<=120}==true })
        assertNull(ReaderNeuralPreviewText.forVoice("phonon-en:unknown"))
        assertNull(ReaderNeuralPreviewText.forVoice("kitten-pico-es:unknown:es"))
        assertEquals(ReaderNeuralPreviewText.forVoice("magpie:0:ar-MSA"),ReaderNeuralPreviewText.forVoice("magpie:0:ar-AE"))
        assertNotEquals(ReaderNeuralPreviewText.forVoice("magpie:1:en"),ReaderNeuralPreviewText.forVoice(choice.voice))
    }
    @Test fun exactInstalledVoiceRendersAndReleasesBeforeReturn() {
        val f=Fixture(choice)
        val result=checkNotNull(f.run())
        assertEquals(2,ReaderNeuralAudioContract.validate(result.wav)?.frames)
        assertEquals(2/24000.0,result.duration,0.0)
        assertEquals(listOf("acquire","open","render","close","release"),f.events)
        assertFalse(f.owner.hasSession)
    }
    @Test fun rejectsWrongPackageUnavailableAndMissingPreviewPermission() {
        val f=Fixture(choice)
        assertNull(f.run(choice.copy(packages=setOf("other"))))
        f.installed=false
        assertNull(f.run())
        assertTrue(f.events.isEmpty())
        val readingOnly=Fixture(choice,setOf(ReaderNeuralReadingGate.Use.READING))
        assertNull(readingOnly.run())
        assertTrue(readingOnly.events.isEmpty())
    }
    @Test fun cancellationBeforeOpenAndDuringRender() {
        val f=Fixture(choice)
        f.cancelled=true
        assertNull(f.run())
        assertTrue(f.events.isEmpty())
        f.cancelled=false;f.cancelDuring=true
        assertNull(f.run())
        assertEquals(listOf("acquire","open","render","close","release"),f.events)
        assertFalse(f.owner.hasSession)
    }
    @Test fun malformedAudioAndOverLimitAreNotPlayed() {
        val invalid=Fixture(choice)
        invalid.badAudio=true
        assertNull(invalid.run())
        assertFalse(invalid.owner.hasSession)
        val limited=Fixture(choice,limit=2)
        assertNull(limited.run())
        assertEquals(listOf("acquire","open","close","release"),limited.events)
    }
    @Test fun busyReadingSessionIsNeverClosedByPreview() {
        val f=Fixture(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW,ReaderNeuralReadingGate.Use.READING))
        val active=f.owner.start(ReaderNeuralSelection.Stored.Neural(choice),ReaderNeuralReadingGate.Use.READING)
            as ReaderNeuralRuntimeOwner.Start.Started
        assertNull(f.run())
        assertEquals(listOf("acquire","open"),f.events)
        assertTrue(f.preview.recover(f.owner))
        assertTrue(f.owner.hasSession)
        assertTrue(f.owner.close(active.id))
    }
    @Test fun failedCloseRetainsLeaseAndRetriesOnlyOwnToken() {
        val f=Fixture(choice)
        f.closeFails=true
        assertNull(f.run())
        assertTrue(f.owner.hasSession)
        assertFalse(f.events.contains("release"))
        assertNull(f.run())
        assertEquals(1,f.events.count{it=="render"})
        f.closeFails=false
        assertTrue(f.preview.recover(f.owner))
        assertFalse(f.owner.hasSession)
        assertNotNull(f.run())
        assertEquals(2,f.events.count{it=="render"})
        assertEquals(2,f.events.count{it=="release"})
    }
    @Test fun partialOpenHasNoAudioAndSafeCleanupRetry() {
        val f=Fixture(choice)
        f.partialOpen=true;f.closeFails=true
        assertNull(f.run())
        assertTrue(f.owner.hasSession)
        assertFalse(f.events.contains("render"))
        assertFalse(f.events.contains("release"))
        f.closeFails=false
        assertTrue(f.preview.recover(f.owner))
        assertEquals(1,f.events.count{it=="release"})
        assertFalse(f.owner.hasSession)
    }
}
