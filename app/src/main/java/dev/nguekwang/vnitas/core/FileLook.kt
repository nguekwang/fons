package dev.nguekwang.vnitas.core

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * What a file holds, told from its bytes and not its name, so that every file has a viewer
 * (owner, 2027-01-02): a PDF, text, or else bytes.
 */
object FileLook {
    /** How many bytes of a row the bytes viewer shows: as many as fit a phone held upright. */
    const val PER_ROW = 8

    /** The charsets tried for text, in order: a Japanese phone meets all three. */
    private val CHARSETS: List<Charset> = listOf(Charsets.UTF_8) +
        listOf("windows-31j", "EUC-JP").mapNotNull { runCatching { Charset.forName(it) }.getOrNull() }

    fun isPdf(head: ByteArray): Boolean = head.size >= 5 && String(head, 0, 5, Charsets.ISO_8859_1) == "%PDF-"

    /**
     * The charset [bytes] are text in, or null when they are not text. [whole] says they are the
     * whole file; the first bytes of a longer one may end inside a character.
     */
    fun charset(bytes: ByteArray, whole: Boolean): Charset? {
        if (bytes.size >= 2 && (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() || bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())) {
            return if (bytes.size % 2 == 0 || !whole) Charsets.UTF_16 else null
        }
        // Control characters other than tab, line ends, form feed and escape are not written in text.
        if (bytes.any { it in 0..8 || it in 14..26 || it in 28..31 }) return null
        return CHARSETS.firstOrNull { cs ->
            val decoder = cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            !decoder.decode(ByteBuffer.wrap(bytes), CharBuffer.allocate(bytes.size + 1), whole).isError
        }
    }

    /**
     * One row of the bytes viewer: where it starts, [PER_ROW] bytes of [data] from [from] in
     * hexadecimal, then the same as characters ("·" for what is not a printable ASCII one).
     * With no [data] yet, only where it starts.
     */
    fun row(offset: Long, data: ByteArray?, from: Int): String = buildString {
        append("%08X".format(offset))
        if (data == null || from >= data.size) return@buildString
        val n = minOf(PER_ROW, data.size - from)
        append(' ')
        for (i in 0 until PER_ROW) {
            append(' ')
            if (i < n) append("%02X".format(data[from + i].toInt() and 0xFF)) else append("  ")
        }
        append("  ")
        for (i in 0 until n) {
            val c = data[from + i].toInt() and 0xFF
            append(if (c in 0x20..0x7E) c.toChar() else '·')
        }
    }

    /** [text] as the rows of the text viewer: its lines, a very long one cut into pieces a screen can hold. */
    fun lines(text: String, max: Int = 2000): List<String> =
        text.lineSequence().flatMap { if (it.length <= max) sequenceOf(it) else it.chunkedSequence(max) }.toList()
}
