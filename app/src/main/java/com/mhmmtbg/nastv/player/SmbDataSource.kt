package com.mhmmtbg.nastv.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import com.mhmmtbg.nastv.smb.SmbManager
import jcifs.smb.SmbRandomAccessFile
import java.util.ArrayDeque
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * smb://nas/<yol> adreslerini doğrudan NAS'tan okur. Diske önbellek yazmaz.
 *
 * Takılmayı önlemek için ileri okuma yapar: oynatıcı bir parçayı tüketirken sıradaki parça
 * arka planda NAS'tan çekilir (ağ gecikmesi gizlenir). Bellek kullanımı sabittir:
 * kaynak başına en fazla 3 adet 1 MB'lık yeniden kullanılan tampon.
 */
class SmbDataSource(private val smb: SmbManager) : BaseDataSource(true) {

    private class Chunk(val start: Long, val data: ByteArray, val len: Int)

    private var uri: Uri? = null
    private var file: SmbRandomAccessFile? = null
    private var exec: ExecutorService? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var fileSize = 0L
    private var opened = false

    private var cur: Chunk? = null
    private var pending: Future<Chunk>? = null
    private var pendingStart = -1L
    private val pool = ArrayDeque<ByteArray>()

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val path = SmbManager.pathFromUri(dataSpec.uri)
        val f = try {
            smb.openRandomAccess(path, SmbManager.shareFromUri(dataSpec.uri))
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        }
        file = f
        fileSize = try {
            f.length()
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        position = dataSpec.position
        if (position > fileSize) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, fileSize - position)
        } else {
            fileSize - position
        }
        exec = Executors.newSingleThreadExecutor { r -> Thread(r, "nas-readahead").apply { isDaemon = true } }
        cur = null
        pending = null
        pendingStart = -1L
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    private fun obtainBuffer(): ByteArray = synchronized(pool) { pool.pollFirst() } ?: ByteArray(CHUNK)

    private fun recycle(b: ByteArray) {
        synchronized(pool) { if (pool.size < 2) pool.addLast(b) }
    }

    /** Arka plan iş parçacığında çalışır; dosyaya tek iş parçacığı eriştiği için güvenli. */
    private fun readAt(start: Long): Chunk {
        val f = file ?: throw DataSourceException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        val toRead = minOf(CHUNK.toLong(), fileSize - start).toInt().coerceAtLeast(0)
        val arr = obtainBuffer()
        if (toRead == 0) return Chunk(start, arr, 0)
        f.seek(start)
        var total = 0
        while (total < toRead) {
            val r = f.read(arr, total, toRead - total)
            if (r <= 0) break
            total += r
        }
        return Chunk(start, arr, total)
    }

    private fun <T> await(fu: Future<T>): T = try {
        fu.get()
    } catch (e: ExecutionException) {
        val c = e.cause ?: e
        throw if (c is DataSourceException) c else DataSourceException(c, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
    }

    private fun load(pos: Long) {
        val ex = exec ?: throw DataSourceException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        val p = pending
        val next: Chunk = if (p != null && pendingStart == pos) {
            await(p)
        } else {
            // Sarma/atlama: bekleyen ileri okuma boşa gitti, istenen yeri oku
            p?.cancel(false)
            await(ex.submit<Chunk> { readAt(pos) })
        }
        pending = null
        cur?.let { recycle(it.data) }
        cur = next
        // Sıradaki parçayı şimdiden iste
        val nextStart = next.start + next.len
        if (next.len > 0 && nextStart < fileSize) {
            pendingStart = nextStart
            pending = ex.submit<Chunk> { readAt(nextStart) }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        var c = cur
        if (c == null || position < c.start || position >= c.start + c.len) {
            load(position)
            c = cur
        }
        if (c == null || c.len <= 0) return C.RESULT_END_OF_INPUT
        val inBuf = (position - c.start).toInt()
        val n = minOf(length.toLong(), bytesRemaining, (c.len - inBuf).toLong()).toInt()
        System.arraycopy(c.data, inBuf, buffer, offset, n)
        position += n
        bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        pending?.cancel(false)
        pending = null
        cur = null
        val ex = exec
        val f = file
        exec = null
        file = null
        try {
            if (ex != null) {
                // Dosyayı, okumaların yapıldığı iş parçacığında kapat (yarışma olmasın)
                runCatching { ex.submit(Runnable { runCatching { f?.close() } }).get(3, TimeUnit.SECONDS) }
                ex.shutdownNow()
            } else {
                runCatching { f?.close() }
            }
        } finally {
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    companion object {
        const val CHUNK = 1024 * 1024
    }
}

/** Şemaya göre SMB ya da varsayılan (dosya/http) kaynağa yönlendirir. */
class RoutingDataSource(
    private val fallback: DataSource,
    private val smbSource: DataSource,
) : DataSource {
    private var current: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        fallback.addTransferListener(transferListener)
        smbSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val ds = if (dataSpec.uri.scheme.equals("smb", ignoreCase = true)) smbSource else fallback
        current = ds
        return ds.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        current?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            current?.close()
        } finally {
            current = null
        }
    }
}

class NasDataSourceFactory(context: Context, private val smb: SmbManager) : DataSource.Factory {
    private val defaultFactory = DefaultDataSource.Factory(context)
    override fun createDataSource(): DataSource =
        RoutingDataSource(defaultFactory.createDataSource(), SmbDataSource(smb))
}
