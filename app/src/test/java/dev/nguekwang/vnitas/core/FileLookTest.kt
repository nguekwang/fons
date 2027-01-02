package dev.nguekwang.vnitas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/** Every file has a viewer (owner, 2027-01-02): which one is told from the bytes. */
class FileLookTest {
    @Test fun textIsToldFromBytes() {
        assertEquals(Charsets.UTF_8, FileLook.charset("hello\n日本語".toByteArray(), whole = true))
        assertEquals(Charsets.UTF_8, FileLook.charset(ByteArray(0), whole = true))
        val sjis = Charset.forName("windows-31j")
        assertEquals(sjis, FileLook.charset("日本語のメモ".toByteArray(sjis), whole = true))
        assertEquals(Charset.forName("EUC-JP"), FileLook.charset("日本語のメモです".toByteArray(Charset.forName("EUC-JP")), whole = true))
        assertNull(FileLook.charset(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0), whole = true))
        assertNull(FileLook.charset(ByteArray(2048), whole = true))
    }

    /** The first bytes of a longer file may end inside a character. */
    @Test fun aCutCharacterAtTheEndIsStillText() {
        val cut = "日本語".toByteArray().copyOf(8)
        assertEquals(Charsets.UTF_8, FileLook.charset(cut, whole = false))
    }

    @Test fun pdfByItsFirstBytes() {
        assertTrue(FileLook.isPdf("%PDF-1.7\n".toByteArray()))
        assertEquals(false, FileLook.isPdf("hello".toByteArray()))
        assertEquals(false, FileLook.isPdf(ByteArray(2)))
    }

    @Test fun rowsOfBytes() {
        val data = "Hello, w".toByteArray() + byteArrayOf(0, 0xFF.toByte(), 0x41)
        assertEquals("00000000  48 65 6C 6C 6F 2C 20 77  Hello, w", FileLook.row(0, data, 0))
        assertEquals("00000008  00 FF 41                 ··A", FileLook.row(8, data, 8))
        assertEquals("00000010", FileLook.row(16, null, 0))
    }

    @Test fun longLinesAreCut() {
        assertEquals(listOf("ab", "cd", "e", "", "f"), FileLook.lines("abcde\n\nf", max = 2))
    }
}
