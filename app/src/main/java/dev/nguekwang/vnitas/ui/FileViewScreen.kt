package dev.nguekwang.vnitas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.FileLook
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.local.LocalMedia
import dev.nguekwang.vnitas.studio.DocStore
import dev.nguekwang.vnitas.studio.FileDocScreen
import dev.nguekwang.vnitas.ui.common.AppSlider
import dev.nguekwang.vnitas.ui.common.Clearance
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs

/** The viewer of the file at [path]: on this phone when it starts with "/", else on B2. [readOnly]: a copy, not to be written. */
fun viewRoute(path: String, readOnly: Boolean = false) = "view?path=" + android.net.Uri.encode(path) + "&ro=$readOnly"

/** The bytes of a file, read where the screen is. [slow] when every read goes over the network. */
interface Bytes {
    val size: Long
    val slow: Boolean
    suspend fun read(at: Long, n: Int): ByteArray
}

class FileBytes(private val file: File) : Bytes {
    override val size = file.length()
    override val slow = false
    override suspend fun read(at: Long, n: Int): ByteArray = withContext(Dispatchers.IO) {
        RandomAccessFile(file, "r").use { f ->
            val out = ByteArray(minOf(n.toLong(), (f.length() - at).coerceAtLeast(0)).toInt())
            f.seek(at)
            f.readFully(out)
            out
        }
    }
}

/** How a file is shown. */
private sealed interface Look {
    data class Pdf(val file: File) : Look
    data class Doc(val file: File) : Look
    data class Lines(val lines: List<String>) : Look
    data class Raw(val bytes: Bytes) : Look
}

/** Text longer than the editor holds shows as lines that are only read, up to this length; longer still, as bytes. */
private const val LINES_MAX = 8L * 1024 * 1024

@UnstableApi
private suspend fun lookAt(c: AppContainer, path: String): Look {
    val file = if (LocalMedia.isLocal(path)) File(path) else {
        val f = c.repository.get(path) ?: throw UserError("File not found. It may have been deleted")
        if (!c.viewCache.whole(f)) {
            return Look.Raw(object : Bytes {
                override val size = f.size
                override val slow = true
                override suspend fun read(at: Long, n: Int) = c.viewCache.part(path, at, n)
            })
        }
        c.viewCache.copy(f)
    }
    return withContext(Dispatchers.IO) {
        if (!file.isFile) throw UserError("File not found. It may have been deleted")
        val head = ByteArray(5).let { buf -> file.inputStream().use { buf.copyOf(it.read(buf).coerceAtLeast(0)) } }
        when {
            FileLook.isPdf(head) -> Look.Pdf(file)
            file.length() <= DocStore.MAX_TEXT && DocStore.textOf(file) != null -> Look.Doc(file)
            else -> DocStore.read(file, LINES_MAX)?.let { Look.Lines(FileLook.lines(it.first)) } ?: Look.Raw(FileBytes(file))
        }
    }
}

/**
 * The one viewer of every file that is not a video, a song or a picture (owner, 2027-01-02:
 * every file opens in the app, binaries too). A PDF shows its pages, text opens in the document
 * editor (of B2 and GitHub: only read, and drawn when it is Markdown, HTML or SVG), longer text
 * shows as lines, and anything else as its bytes. A B2 file is brought to the phone first; a very
 * long one is read part by part where the screen is.
 */
@UnstableApi
@Composable
fun FileViewScreen(a: Actions, path: String, readOnly: Boolean) {
    var look by remember(path) { mutableStateOf<Look?>(null) }
    LaunchedEffect(path) {
        try {
            look = lookAt(a.c, path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            a.message(ErrorText.of(e))
            a.nav.popBackStack()
        }
    }
    when (val l = look) {
        null -> Box(Modifier.fillMaxSize().background(Ground), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Look.Pdf -> PdfScreen(a, l.file.path)
        is Look.Doc -> FileDocScreen(a, l.file.path, readOnly || !LocalMedia.isLocal(path))
        is Look.Lines -> LinesView(l.lines)
        is Look.Raw -> RawView(a, l.bytes)
    }
}

private val Mono = TextStyle(color = LightGray, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)

/** Long text, line by line. */
@Composable
private fun LinesView(lines: List<String>) {
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize().background(Ground)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp)) {
            items(lines.size) { i -> Text(lines[i], style = Mono) }
        }
        Jump(list, lines.size)
    }
}

/** How many rows are read at once, and how many such parts are kept. */
private const val PART_ROWS = 8192
private const val PARTS_KEPT = 12

/** The bytes of a file: where each row starts, its bytes in hexadecimal, and the same as characters. */
@Composable
fun RawView(a: Actions, bytes: Bytes) {
    val rows = ((bytes.size + FileLook.PER_ROW - 1) / FileLook.PER_ROW).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    if (rows == 0) return Box(Modifier.fillMaxSize().background(Ground)) { EmptyState(Icons.AutoMirrored.Filled.InsertDriveFile) }
    val list = rememberLazyListState()
    val parts = remember(bytes) { mutableStateMapOf<Int, ByteArray>() }
    val seen by remember {
        derivedStateOf {
            val shown = list.layoutInfo.visibleItemsInfo
            (shown.firstOrNull()?.index ?: 0) / PART_ROWS..(shown.lastOrNull()?.index ?: 0) / PART_ROWS
        }
    }
    LaunchedEffect(bytes, seen) {
        for (p in seen) if (p !in parts) {
            // Passing by on the way to another place asks the network for nothing.
            if (bytes.slow) delay(200)
            try {
                val data = bytes.read(p.toLong() * PART_ROWS * FileLook.PER_ROW, PART_ROWS * FileLook.PER_ROW)
                if (parts.size >= PARTS_KEPT) parts.keys.maxByOrNull { abs(it - p) }?.let(parts::remove)
                parts[p] = data
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                a.message(ErrorText.of(e))
                return@LaunchedEffect
            }
        }
    }
    Column(Modifier.fillMaxSize().background(Ground)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp)) {
            items(rows) { i ->
                Text(FileLook.row(i.toLong() * FileLook.PER_ROW, parts[i / PART_ROWS], i % PART_ROWS * FileLook.PER_ROW), style = Mono, maxLines = 1, softWrap = false)
            }
        }
        Jump(list, rows)
    }
}

/** From how many rows on the slider is there: fewer are scrolled by hand. */
private const val JUMP_FROM = 2000

/** The shared slider under a very long list: where the screen is in it, and dragged, it goes there. */
@Composable
private fun Jump(list: LazyListState, rows: Int) {
    if (rows < JUMP_FROM) return
    val scope = rememberCoroutineScope()
    AppSlider(
        list.firstVisibleItemIndex / (rows - 1f),
        { v -> scope.launch { list.scrollToItem((v * (rows - 1)).toInt()) } },
        Modifier.fillMaxWidth().padding(vertical = Clearance),
    )
}
