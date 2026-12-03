package com.mhmmtbg.nastv.smb

import android.net.Uri
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import com.mhmmtbg.nastv.data.AppSettings
import com.mhmmtbg.nastv.data.SettingsStore
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.EnumSet
import java.util.concurrent.TimeUnit

data class SmbEntry(
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val created: Long,
    val modified: Long,
)

/** NAS'a SMB2/3 ile erişim. Tek bağlantı paylaşılır, koparsa yeniden kurulur. */
class SmbManager(private val settings: SettingsStore) {

    private val client = SMBClient(
        SmbConfig.builder()
            .withTimeout(30, TimeUnit.SECONDS)
            .withSoTimeout(90, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build()
    )

    private val lock = Any()
    private var conn: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null
    private var key: String? = null

    private fun keyOf(s: AppSettings) = listOf(s.host, s.share, s.user, s.pass, s.domain).joinToString("\u0001")

    private class Opened(val conn: Connection, val session: Session, val share: DiskShare)

    private fun openFor(s: AppSettings): Opened {
        if (s.host.isBlank() || s.share.isBlank()) throw IOException("NAS adresi veya paylaşım adı girilmemiş")
        val (host, port) = splitHostPort(s.host)
        val c = client.connect(host, port)
        try {
            val auth = if (s.user.isBlank()) AuthenticationContext.guest()
            else AuthenticationContext(s.user, s.pass.toCharArray(), s.domain.ifBlank { null })
            val ses = c.authenticate(auth)
            val sh = ses.connectShare(s.share) as? DiskShare
                ?: throw IOException("'${s.share}' bir dosya paylaşımı değil")
            return Opened(c, ses, sh)
        } catch (e: Exception) {
            runCatching { c.close() }
            throw e
        }
    }

    private fun share(): DiskShare = synchronized(lock) {
        val s = settings.current
        val k = keyOf(s)
        val cur = share
        if (cur != null && k == key && cur.isConnected && conn?.isConnected == true) return cur
        resetLocked()
        val o = openFor(s)
        conn = o.conn; session = o.session; share = o.share; key = k
        o.share
    }

    private fun resetLocked() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { conn?.close() }
        share = null; session = null; conn = null; key = null
    }

    fun reset() = synchronized(lock) { resetLocked() }

    private fun <T> withShare(block: (DiskShare) -> T): T {
        return try {
            block(share())
        } catch (e: SMBApiException) {
            throw e
        } catch (e: Exception) {
            reset()
            block(share())
        }
    }

    fun list(rel: String): List<SmbEntry> = withShare { sh -> listOn(sh, rel) }

    private fun listOn(sh: DiskShare, rel: String): List<SmbEntry> =
        sh.list(toSmb(rel))
            .filter { it.fileName != "." && it.fileName != ".." }
            .map {
                SmbEntry(
                    name = it.fileName,
                    isDir = (it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L,
                    size = it.endOfFile,
                    created = it.creationTime.toEpochMillis(),
                    modified = it.lastWriteTime.toEpochMillis(),
                )
            }

    private fun openReadOn(sh: DiskShare, rel: String): File =
        sh.openFile(
            toSmb(rel),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )

    fun openRead(rel: String): File = withShare { sh -> openReadOn(sh, rel) }

    fun readAll(rel: String, maxBytes: Int = 8 * 1024 * 1024): ByteArray = withShare { sh ->
        openReadOn(sh, rel).use { f ->
            val size = f.fileInformation.standardInformation.endOfFile
            if (size > maxBytes) throw IOException("Dosya çok büyük: $rel")
            val buf = ByteArray(size.toInt())
            val n = readFully(f, buf, 0L, buf.size)
            if (n == buf.size) buf else buf.copyOf(n)
        }
    }

    fun writeFile(rel: String, bytes: ByteArray) = withShare { sh ->
        sh.openFile(
            toSmb(rel),
            EnumSet.of(AccessMask.GENERIC_WRITE),
            EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            null,
        ).use { f ->
            f.write(bytes, 0L)
        }
        Unit
    }

    /** OpenSubtitles "moviehash" (boyut + ilk ve son 64 KB'ın 64-bit toplamı). */
    fun osHash(rel: String): String = withShare { sh ->
        openReadOn(sh, rel).use { f ->
            val size = f.fileInformation.standardInformation.endOfFile
            val chunk = 65536
            var hash = size
            val buf = ByteArray(chunk)
            fun sumAt(off: Long) {
                val len = minOf(chunk.toLong(), size - off).toInt()
                if (len <= 0) return
                val n = readFully(f, buf, off, len)
                val bb = ByteBuffer.wrap(buf, 0, n - n % 8).order(ByteOrder.LITTLE_ENDIAN)
                while (bb.remaining() >= 8) hash += bb.long
            }
            sumAt(0L)
            sumAt(maxOf(0L, size - chunk))
            "%016x".format(hash)
        }
    }

    /** Ayarları kaydetmeden önce bağlantıyı dener; kök klasördeki öğeleri döner. */
    fun test(s: AppSettings): List<SmbEntry> {
        val o = openFor(s)
        try {
            return listOn(o.share, s.basePath)
        } finally {
            runCatching { o.share.close() }
            runCatching { o.session.close() }
            runCatching { o.conn.close() }
        }
    }

    companion object {
        fun toSmb(rel: String): String = rel.trim('/').replace('/', '\\')

        fun uriFor(rel: String): Uri =
            Uri.Builder().scheme("smb").authority("nas").path("/" + rel.trim('/')).build()

        fun pathFromUri(uri: Uri): String = (uri.path ?: "").trimStart('/')

        fun splitHostPort(h: String): Pair<String, Int> {
            val t = h.trim()
            val idx = t.lastIndexOf(':')
            if (idx > 0) {
                val p = t.substring(idx + 1).toIntOrNull()
                if (p != null) return t.substring(0, idx) to p
            }
            return t to 445
        }

        fun readFully(f: File, buf: ByteArray, fileOffset: Long, len: Int): Int {
            var total = 0
            while (total < len) {
                val r = f.read(buf, fileOffset + total, total, len - total)
                if (r <= 0) break
                total += r
            }
            return total
        }
    }
}
