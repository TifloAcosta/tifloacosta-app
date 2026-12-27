package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderNavigationTest {
    @Test fun longReaderChoicesUseExplicitAccessiblePages() {
        fun source(name:String):String {
            val relative="src/main/java/com/tifloacosta/nativeprototype/"+name
            return requireNotNull(listOf(java.io.File(relative),java.io.File("app",relative),java.io.File("android-native-prototype/app",relative)).firstOrNull{it.isFile}).readText()
        }
        val controls=source("NativeReaderSettings.kt")
        assertTrue(controls.contains("val paged = choices.size > 12"))
        assertTrue(controls.contains("ReaderPagedChoiceDialog(label, choices, current"))
        assertTrue(controls.contains("val count=((choices.size+11)/12).coerceAtLeast(1)"))
        assertTrue(controls.contains("for(index in first until last)"))
        assertTrue(controls.contains("page=current+1"))
        assertTrue(controls.contains("enabled=current+1<count"))
        assertTrue(controls.contains("this.selected=index==selected"))
        assertTrue(controls.contains("scroll.scrollTo(0)"))
        val audio=source("NativeReaderAudio.kt")
        assertTrue(audio.contains("ReaderNavigation.percentageStep(here-minimum,maximum-minimum,forward)"))
        assertTrue(audio.contains("ReaderNavigation.chapterStep(chapterPoints,here,forward)"))
        assertTrue(audio.contains("prefs.edit().putInt(\"audio.navigation.\"+book.id,navigationMode)"))
    }

    @Test fun fivePercentIsRelativeToCurrentReadingProgress() {
        assertEquals(42, ReaderNavigation.percentageStep(37, 100, true))
        assertEquals(32, ReaderNavigation.percentageStep(37, 100, false))
        assertEquals(100, ReaderNavigation.percentageStep(96, 100, true))
        assertEquals(0, ReaderNavigation.percentageStep(3, 100, false))
    }

    @Test fun previousChapterSkipsStartOfCurrentChapter() {
        val chapters = listOf(0,100,200,300,400)
        assertEquals(300,ReaderNavigation.chapterStep(chapters,455,false))
        assertEquals(200,ReaderNavigation.chapterStep(chapters,312,false))
        assertEquals(400,ReaderNavigation.chapterStep(chapters,355,true))
        assertEquals(300,ReaderNavigation.chapterStep(chapters,400,false))
        assertEquals(null,ReaderNavigation.chapterStep(chapters,45,false))
        assertEquals(null,ReaderNavigation.chapterStep(chapters,455,true))
        assertEquals(100,ReaderNavigation.chapterStep(chapters,45,true))
        assertEquals(423,ReaderNavigation.percentageStep(373,1000,true))
        assertEquals(323,ReaderNavigation.percentageStep(373,1000,false))
    }

    @Test fun percentagesAreSafeForEmptyAndSmallDocuments() {
        assertEquals(0, ReaderNavigation.percentageStep(0, 0, true))
        assertEquals(1, ReaderNavigation.percentageStep(0, 2, true))
        assertEquals(1, ReaderNavigation.percentageStep(2, 2, false))
    }

    @Test fun navigationByWordDoesNotAllocateAllWordUnits() {
        val text = "Uno dos tres"
        assertEquals(4, ReaderNavigation.nextWordStart(text, 0))
        assertEquals(8, ReaderNavigation.nextWordStart(text, 4))
        assertEquals(8, ReaderNavigation.nextWordStart(text, 8))
        assertEquals(4, ReaderNavigation.previousWordStart(text, 8))
        assertEquals(0, ReaderNavigation.previousWordStart(text, 4))
        assertEquals("dos", ReaderNavigation.wordAt(text, 4))
    }

    @Test fun pdfPagesPreserveSourceNumbersAndRequireRecognizedMarkers() {
        val text = "Página 1\nA\n\nPágina 3\nB"
        val third = text.indexOf("Página 3")
        assertEquals(listOf(0, third), ReaderNavigation.pdfPageStarts(text, "PDF"))
        assertEquals(3, ReaderNavigation.pdfPageNumberAt(text, third))
        assertEquals(third, ReaderNavigation.chapterStep(listOf(0, third), 0, true))
        assertEquals(0, ReaderNavigation.chapterStep(listOf(0, third), third, false))
        assertTrue(ReaderNavigation.pdfPageStarts(text, "txt").isEmpty())
        assertTrue(ReaderNavigation.pdfPageStarts("Intro\n\n" + text, "pdf").isEmpty())
        assertTrue(ReaderNavigation.pdfPageStarts("Página 1\nA\n\nPágina 1\nB", "pdf").isEmpty())
    }

    @Test fun headingsIncludeMarkdownAndPlainSectionsWithoutInventingIntroHeading() {
        val text = "Introducción sin marca\n\n# Tema\nA\n\nCapítulo 2\nB"
        val first = text.indexOf("# Tema")
        val second = text.indexOf("Capítulo 2")
        val headings = ReaderNavigation.headingStarts(text)
        assertEquals(listOf(first, second), headings)
        assertEquals(first, ReaderNavigation.chapterStep(headings, 0, true))
        assertEquals(second, ReaderNavigation.chapterStep(headings, first, true))
        assertNull(ReaderNavigation.chapterStep(headings, first, false))
        assertTrue(ReaderNavigation.headingStarts("Texto sin encabezados").isEmpty())
    }

    @Test fun navigationIdsRemainStableAndStructuralModesAreConditional() {
        assertEquals(listOf(0,1,2,3,4,5,6,7), NativeReaderPlaybackStrings.modes("es", true).map { it.first })
        assertEquals(listOf(0,1,2,8,9,3,4,5,6,7), NativeReaderPlaybackStrings.modes("es", true, true, true).map { it.first })
    }

    @Test fun chapterNavigationOnlyRecognizesHeadings() {
        val text = "Prólogo\nAlgo de texto.\nCapítulo 1. Comienzo\nTexto\nCAPÍTULO II. Continúa\nFin"
        val headings = ReaderNavigation.chapterStarts(text)
        assertEquals(3, headings.size)
        assertEquals(0, headings.first())
        assertTrue(headings[1] < headings[2])
        assertTrue(ReaderNavigation.chapterStarts("Texto sin capítulos reconocibles.").isEmpty())
    }

    @Test fun selectionRangePreservesSurrogatePairsAndAbsoluteOffsets() {
        val text="a\uD83D\uDE00 café"
        assertEquals(1,NativeReaderSelectionRange.boundary(text,2))
        assertEquals(3,NativeReaderSelectionRange.step(text,1,true,false))
        assertEquals(1,NativeReaderSelectionRange.step(text,3,false,false))
        assertEquals(0,NativeReaderSelectionRange.step(text,0,false,false))
        assertEquals(text.length,NativeReaderSelectionRange.step(text,text.length,true,false))
    }

    @Test fun conversionAndPauseBookmarkHaveIndependentOwners() {
        fun source(name:String):String {
            val relative="src/main/java/com/tifloacosta/nativeprototype/"+name
            return requireNotNull(listOf(java.io.File(relative),java.io.File("app",relative),java.io.File("android-native-prototype/app",relative)).firstOrNull{it.isFile}).readText()
        }
        val controls=source("NativeReaderSettings.kt")
        assertTrue(controls.contains("LocalNativeAdjustableMenus.current"))
        assertTrue(controls.contains("requested>current -> adjust(1)"))
        val owner=source("NativeReaderConversionOwner.kt")
        assertTrue(owner.contains("CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)"))
        assertTrue(owner.contains("store.importGeneratedAudio(file"))
        assertTrue(owner.contains("old==\"running\" || old==\"interrupted\""))
        val actions=source("NativeReaderDocumentActions.kt")
        assertTrue(actions.contains("NativeReaderConversionOwner.start(context.applicationContext"))
        assertFalse(actions.contains("onDispose { staged?.delete() }"))
        val service=source("NativeReaderPlaybackService.kt")
        assertTrue(service.contains("ACTION_PAUSE_QUIET -> pauseReading()"))
        assertTrue(service.contains("playing && markPause &&"))
        assertTrue(service.contains("persist(markPause=savePause)"))
        assertTrue(service.contains("pausedTextOffset = if(markPause) textOffset else latest.pausedTextOffset"))
    }
}
