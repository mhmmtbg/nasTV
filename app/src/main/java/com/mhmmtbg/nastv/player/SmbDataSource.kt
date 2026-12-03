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
import jcifs.smb.SmbRandomAccessFile
import com.mhmmtbg.nastv.smb.SmbManager

/** smb://nas/<yol> adreslerini doğrudan NAS'tan, ileri okuma tamponuyla okur. */
class SmbDataSource(private val smb: SmbManager) : BaseDataSource(true) {

    private var uri: Uri? = null
    private var file: SmbRandomAccessFile? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var fileSize = 0L
    private var opened = false

    private val buf = ByteArray(CHUNK)
    private var bufStart = -1L
    private var bufLen = 0

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val path = SmbManager.pathFromUri(dataSpec.uri)
        val f = try {
            smb.openRandomAccess(path)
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
        bufStart = -1L
        bufLen = 0
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (bufStart < 0 || position < bufStart || position >= bufStart + bufLen) fill()
        if (bufLen <= 0) return C.RESULT_END_OF_INPUT
        val inBuf = (position - bufStart).toInt()
        val n = minOf(length.toLong(), bytesRemaining, (bufLen - inBuf).toLong()).toInt()
        System.arraycopy(buf, inBuf, buffer, offset, n)
        position += n
        bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    private fun fill() {
        val f = file ?: throw DataSourceException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        val toRead = minOf(CHUNK.toLong(), fileSize - position).toInt()
        bufStart = position
        if (toRead <= 0) {
            bufLen = 0
            return
        }
        bufLen = try {
            f.seek(position)
            var total = 0
            while (total < toRead) {
                val r = f.read(buf, total, toRead - total)
                if (r <= 0) break
                total += r
            }
            total
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            file?.close()
        } catch (e: Exception) {
            // yok say
        } finally {
            file = null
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
