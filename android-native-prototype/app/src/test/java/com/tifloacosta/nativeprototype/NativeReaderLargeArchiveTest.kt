package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NativeReaderLargeArchiveTest {
    @Test fun zipCanContainMoreThanFourThousandParts() {
        val root = Files.createTempDirectory("reader-large-zip").toFile()
        try {
            val archive = File(root, "large.zip")
            ZipOutputStream(archive.outputStream()).use { zip ->
                repeat(4_001) { index ->
                    zip.putNextEntry(ZipEntry("part-$index.mp3"))
                    zip.write(index % 256)
                    zip.closeEntry()
                }
            }
            val files = NativeReaderArchives.extract(archive, "daisy", File(root, "stage"))
            assertEquals(4_001, files.size)
            assertEquals(4_000 % 256, files.getValue("part-4000.mp3").readBytes()[0].toInt() and 255)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun copyReportsInsufficientSpaceBeforeReadingADeclaredOversizedEntry() {
        val root = Files.createTempDirectory("reader-space").toFile()
        try {
            val output = ByteArrayOutputStream()
            val failure = runCatching {
                NativeReaderArchives.copyToDisk(
                    ByteArrayInputStream(byteArrayOf(1)), output, File(root, "part"), Long.MAX_VALUE
                )
            }.exceptionOrNull()
            assertTrue(failure is IOException && failure.message.orEmpty().contains("Espacio insuficiente"))
            assertEquals(0, output.size())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun backupRecognizesTracksBeyondTheFirstThousand() {
        assertTrue(NativeReaderBackup.safeDataPath("01234567-89ab-cdef-0123-456789abcdef.4000.mp3"))
    }
}
