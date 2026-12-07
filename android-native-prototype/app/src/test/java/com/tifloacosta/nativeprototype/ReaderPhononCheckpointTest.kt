package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class ReaderPhononCheckpointTest {
    @Test fun nativeCheckpointRoundTripsAndRejectsDamage() {
        val pcm=ReaderLocalPCM(100)
        pcm.append(floatArrayOf(0f,.5f,-.5f,1f,-1f)){false}
        val wav=pcm.finish{false}
        val identity="doc:es:prueba"
        val bytes=ReaderPhononCheckpoint.create(identity,100,340,3,wav)!!.encode()
        val decoded=ReaderPhononCheckpoint.decode(bytes,identity,100)!!
        assertEquals(100,decoded.start)
        assertEquals(340,decoded.end)
        assertEquals(3,decoded.frame)
        assertArrayEquals(wav,decoded.data)
        assertNull(ReaderPhononCheckpoint.decode(bytes,"other",100))
        assertNull(ReaderPhononCheckpoint.decode(bytes,identity,99))
        assertNull(ReaderPhononCheckpoint.decode(bytes.copyOf(bytes.size-1),identity,100))
        val bad=bytes.copyOf()
        bad[bad.size-5]=(bad[bad.size-5].toInt() xor 1).toByte()
        assertNull(ReaderPhononCheckpoint.decode(bad,identity,100))
        assertNull(ReaderPhononCheckpoint.create(identity,100,341,3,wav))
        assertNull(ReaderPhononCheckpoint.create(identity,100,110,5,wav))
        assertNotEquals(ReaderPhononCheckpoint.identity("doc","texto","rev","voz","es"),
            ReaderPhononCheckpoint.identity("doc","texto","rev2","voz","es"))
    }

    @Test fun stalledMediaAndSynthesisRemainBounded() {
        val playback=ReaderPlaybackWatchdog()
        playback.begin(0,240_000,0); playback.started(0)
        assertTrue(playback.sample(24_000,1000))
        assertEquals(ReaderPlaybackWatchdog.Action.ReleaseForRetry,playback.poll(9000))
        assertEquals(ReaderPlaybackWatchdog.Action.Restart(24_000),playback.poll(10000))
        playback.started(10000)
        assertEquals(ReaderPlaybackWatchdog.Action.ReleaseForRetry,playback.poll(18000))
        assertEquals(ReaderPlaybackWatchdog.Action.Restart(24_000),playback.poll(20000))
        playback.started(20000)
        assertEquals(ReaderPlaybackWatchdog.Action.GiveUp,playback.poll(28000))
        val synth=ReaderSynthesisWatchdog()
        assertTrue(synth.begin(0))
        assertEquals(ReaderSynthesisWatchdog.Action.CANCEL,synth.poll(60_000))
        assertEquals(ReaderSynthesisWatchdog.Action.BLOCKED,synth.poll(70_000))
        assertFalse(synth.begin(70_001))
        assertEquals(ReaderSynthesisWatchdog.Completion.TIMED_OUT,synth.finish(70_002))
        assertTrue(synth.begin(70_003))
    }
}
