package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeVideoSubtitlesTest {
    @Test fun srtAndOverlapSurviveBackwardSeek() {
        val cues=NativeVideoSubtitles.parse("2\r\n00:00:02,000 --> 00:00:04,000\r\n<b>Dos</b>\r\n\r\n1\r\n00:00:01,000 --> 00:00:03,000\r\nUno &amp; más\r\n")
        val t=NativeVideoSubtitles.Timeline(cues)
        assertEquals(2,cues.size)
        assertEquals("",t.at(999))
        assertEquals("Uno & más",t.at(1000))
        assertEquals("Uno & más\nDos",t.at(2000))
        assertEquals("Dos",t.at(3000))
        assertEquals("",t.at(4000))
        assertEquals("Uno & más",t.at(1500))
    }
    @Test fun webvttHandlesIdentifiersSettingsAndIgnoresNotes() {
        val s="\uFEFFWEBVTT\n\nNOTE\n00:01.000 --> 00:09.000\nIgnored\n\ncue-a\n00:01.100 --> 00:02.500 align:start\n<v Narrador>Hola</v>\n\n00:02.500 --> 00:03.200\nAdiós"
        val t=NativeVideoSubtitles.Timeline(NativeVideoSubtitles.parse(s))
        assertEquals("Hola",t.at(1100))
        assertEquals("Adiós",t.at(2500))
        assertEquals("",t.at(3200))
    }
    @Test fun invalidTimingAndEmptyCuesAreIgnored() {
        assertTrue(NativeVideoSubtitles.parse("00:61.000 --> 00:62.000\nWrong\n\n00:02.000 --> 00:01.000\nWrong\n\n00:01.000 --> 00:02.000\n<b></b>").isEmpty())
    }
    @Test fun sizeIsBounded() {
        assertTrue(runCatching { NativeVideoSubtitles.parse("x".repeat(NativeVideoSubtitles.MAX_BYTES+1)) }.isFailure)
    }
}
