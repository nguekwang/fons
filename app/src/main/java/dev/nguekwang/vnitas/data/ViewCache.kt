package dev.nguekwang.vnitas.data

import android.content.Context
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.ApiException
import dev.nguekwang.vnitas.core.Hash
import dev.nguekwang.vnitas.data.db.DownloadStatus
import dev.nguekwang.vnitas.data.db.MediaFile
import dev.nguekwang.vnitas.image.trimOldest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/**
 * Files of B2 and GitHub brought to the phone only to be looked at (owner, 2027-01-02: every file
 * opens in the app). Each lies in a folder of its own under the cache, under its own name, so a
 * viewer finds no other file beside it. The copies used longest ago go when there are too many.
 */
@UnstableApi
class ViewCache(private val context: Context, private val c: AppContainer) {
    private val b2Dir get() = File(context.cacheDir, "view")
    private val gitDir get() = File(context.cacheDir, "git")

    /** Whether [file] of B2 is brought whole; a longer one is read in parts ([part]). */
    fun whole(file: MediaFile): Boolean = file.size <= if (file.ext == "pdf") PDF_MAX else WHOLE_MAX

    /** [file] of B2 on this phone: its download when there is one, else a copy brought now. */
    suspend fun copy(file: MediaFile): File = withContext(Dispatchers.IO) {
        val d = c.db.downloads().get(file.path)
        if (d != null && d.status == DownloadStatus.DONE && File(d.localPath).exists()) return@withContext File(d.localPath)
        val kept = File(b2Dir, "${Hash.sha1Hex(file.fileId + file.path)}/${file.name}")
        if (kept.isFile && kept.length() == file.size) {
            kept.setLastModified(System.currentTimeMillis())
            return@withContext kept
        }
        kept.parentFile?.mkdirs()
        // Under another name until it is whole: a broken connection never leaves half a file.
        val part = File(kept.path + PART)
        try {
            c.mediaHttp.newCall(Request.Builder().url(url(file.path)).build()).execute().use { r ->
                if (!r.isSuccessful) throw ApiException(r.code, "download", "HTTP ${r.code}")
                part.outputStream().use { out ->
                    val src = r.body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        // Leaving the screen stops it.
                        coroutineContext.ensureActive()
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            if (!part.renameTo(kept)) throw IOException("Could not save the file")
        } finally {
            part.delete()
        }
        trim(b2Dir, kept)
        kept
    }

    /** [n] bytes of the B2 file at [path] from [at] on (fewer at its end). */
    suspend fun part(path: String, at: Long, n: Int): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url(path)).header("Range", "bytes=$at-${at + n - 1}").build()
        c.mediaHttp.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiException(r.code, "download", "HTTP ${r.code}")
            r.body.bytes()
        }
    }

    /**
     * The file at [path] of the repository [repo] (on [ref], else its default branch), kept for an
     * hour (longer when GitHub cannot be reached). Null when there is none.
     */
    suspend fun git(repo: String, path: String, ref: String?): File? = withContext(Dispatchers.IO) {
        val kept = File(gitDir, "${Hash.sha1Hex("$repo/$path@${ref.orEmpty()}")}/${path.substringAfterLast('/')}")
        if (!kept.isFile || System.currentTimeMillis() - kept.lastModified() > 3_600_000) {
            val there = try {
                c.github.download(repo, path, kept, ref)
            } catch (e: dev.nguekwang.vnitas.core.UserError) {
                if (!kept.isFile) throw e
                true
            }
            if (!there) return@withContext null
            trim(gitDir, kept)
        }
        kept
    }

    private suspend fun url(path: String) = c.downloadAuth.urlFor(c.mediaBaseUrl(), path)

    private fun trim(dir: File, keep: File) = trimOldest(dir, MAX_BYTES) { it != keep && !it.name.endsWith(PART) && !it.name.endsWith(".tmp") }

    companion object {
        /** A B2 file up to this length is brought whole; a longer one shows as bytes, read where the screen is. */
        const val WHOLE_MAX = 16L * 1024 * 1024

        /** A PDF is drawn from the whole file only, so more of it is brought. */
        const val PDF_MAX = 256L * 1024 * 1024

        /** Limit of each of the two folders of copies. */
        const val MAX_BYTES = 512L * 1024 * 1024
        private const val PART = ".part"
    }
}
