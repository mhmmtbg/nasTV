package com.mhmmtbg.nastv.smb

import android.net.Uri
import com.mhmmtbg.nastv.data.AppSettings
import com.mhmmtbg.nastv.data.SettingsStore
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbAuthException
import jcifs.smb.SmbFile
import jcifs.smb.SmbRandomAccessFile
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties

data class SmbEntry(
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val created: Long,
    val modified: Long,
)

/** Bağlantı bilgisi (kaydedilmemiş ayarlarla da kullanılabilsin diye ayrı). */
data class SmbLogin(val host: String, val user: String, val pass: String, val domain: String = "") {
    companion object {
        fun of(s: AppSettings) = SmbLogin(s.host, s.user, s.pass, s.domain)
    }
}

/** NAS'a SMB1/2/3 erişimi (jcifs-ng). */
class SmbManager(private val settings: SettingsStore) {

    val base: CIFSContext by lazy {
        val p = Properties()
        p.setProperty("jcifs.smb.client.minVersion", "SMB1")
        p.setProperty("jcifs.smb.client.maxVersion", "SMB311")
        p.setProperty("jcifs.smb.client.responseTimeout", "30000")
        p.setProperty("jcifs.smb.client.soTimeout", "60000")
        p.setProperty("jcifs.smb.client.connTimeout", "7000")
        p.setProperty("jcifs.smb.client.sessionTimeout", "60000")
        p.setProperty("jcifs.smb.client.dfs.disabled", "true")
        p.setProperty("jcifs.resolveOrder", "DNS,BCAST")
        p.setProperty("jcifs.netbios.soTimeout", "1200")
        p.setProperty("jcifs.netbios.retryCount", "1")
        // Daha büyük okuma istekleri: SMB2/3'te her istekte 1 MB'a kadar veri (4K remux'ta takılmayı azaltır).
        // Sunucu daha küçüğünü kabul ediyorsa otomatik olarak onunla sınırlanır.
        p.setProperty("jcifs.smb.client.rcv_buf_size", "1114112")
        p.setProperty("jcifs.smb.client.snd_buf_size", "1114112")
        p.setProperty("jcifs.smb.maxBuffers", "8")
        BaseContext(PropertyConfiguration(p))
    }

    private val lock = Any()
    private var ctxKey: String? = null
    private var ctx: CIFSContext? = null

    fun contextFor(l: SmbLogin): CIFSContext =
        if (l.user.isBlank()) base.withGuestCrendentials()
        else base.withCredentials(NtlmPasswordAuthenticator(l.domain.ifBlank { null }, l.user, l.pass))

    private fun ctx(): CIFSContext = synchronized(lock) {
        val l = SmbLogin.of(settings.current)
        val k = "${l.host}|${l.user}|${l.pass}|${l.domain}"
        val c = ctx
        if (c != null && k == ctxKey) return c
        val n = contextFor(l)
        ctx = n; ctxKey = k
        n
    }

    private fun shareUrl(host: String, share: String, rel: String, dir: Boolean): String = buildString {
        append("smb://").append(host).append('/')
        if (share.isNotBlank()) append(share.trim('/')).append('/')
        val r = rel.trim('/')
        if (r.isNotEmpty()) {
            append(r)
            if (dir) append('/')
        }
    }

    private fun file(rel: String, dir: Boolean, share: String? = null): SmbFile {
        val s = settings.current
        if (!s.configured) throw IOException("NAS ayarlanmamış")
        return SmbFile(shareUrl(s.host, share?.takeIf { it.isNotBlank() } ?: s.share, rel, dir), ctx())
    }

    private fun toEntries(files: Array<SmbFile>): List<SmbEntry> = files.map { f ->
        val dir = f.isDirectory
        SmbEntry(
            name = f.name.trimEnd('/'),
            isDir = dir,
            size = if (dir) 0L else f.length(),
            created = runCatching { f.createTime() }.getOrDefault(0L),
            modified = runCatching { f.lastModified() }.getOrDefault(0L),
        )
    }.filter { it.name != "." && it.name != ".." }

    fun list(rel: String): List<SmbEntry> = toEntries(file(rel, true).listFiles())

    fun openRandomAccess(rel: String, share: String? = null): SmbRandomAccessFile =
        SmbRandomAccessFile(file(rel, false, share), "r")

    /** Başka bir paylaşımdaki klasörü listeler (kişisel klasörler için). */
    fun listIn(share: String, rel: String): List<SmbEntry> = toEntries(file(rel, true, share).listFiles())

    fun readAllIn(share: String?, rel: String, maxBytes: Int): ByteArray {
        val f = file(rel, false, share)
        if (f.length() > maxBytes) throw IOException("Dosya çok büyük: $rel")
        return f.openInputStream().use { it.readBytes() }
    }

    fun openInputIn(share: String?, rel: String): java.io.InputStream = file(rel, false, share).openInputStream()

    fun readBytesOrNull(rel: String): ByteArray? {
        val f = file(rel, false)
        if (!f.exists()) return null
        return f.openInputStream().use { it.readBytes() }
    }

    fun readAll(rel: String, maxBytes: Int = 8 * 1024 * 1024): ByteArray {
        val f = file(rel, false)
        if (f.length() > maxBytes) throw IOException("Dosya çok büyük: $rel")
        return f.openInputStream().use { it.readBytes() }
    }

    fun writeFile(rel: String, bytes: ByteArray) {
        file(rel, false).openOutputStream().use { it.write(bytes) }
    }

    fun ensureDir(rel: String) {
        val f = file(rel, true)
        if (!f.exists()) f.mkdirs()
    }

    /** Dosya yoksa null; bağlantı hatasında istisna fırlatır. */
    fun readTextOrNull(rel: String): String? {
        val f = file(rel, false)
        if (!f.exists()) return null
        return f.openInputStream().use { String(it.readBytes(), Charsets.UTF_8) }
    }

    /** Önce geçici dosyaya yazıp sonra yerine koyar (yarım dosya kalmasın). */
    fun writeTextAtomic(rel: String, text: String) {
        val tmp = "$rel.tmp"
        writeFile(tmp, text.toByteArray(Charsets.UTF_8))
        val t = file(tmp, false)
        val target = file(rel, false)
        if (target.exists()) target.delete()
        t.renameTo(target)
    }

    /** OpenSubtitles dosya imzası ve boyutu. */
    fun osHash(rel: String): Pair<String, Long> {
        openRandomAccess(rel).use { raf ->
            val size = raf.length()
            val chunk = 65536
            var hash = size
            val buf = ByteArray(chunk)
            fun sumAt(off: Long) {
                val len = minOf(chunk.toLong(), size - off).toInt()
                if (len <= 0) return
                raf.seek(off)
                var total = 0
                while (total < len) {
                    val r = raf.read(buf, total, len - total)
                    if (r <= 0) break
                    total += r
                }
                val bb = ByteBuffer.wrap(buf, 0, total - total % 8).order(ByteOrder.LITTLE_ENDIAN)
                while (bb.remaining() >= 8) hash += bb.long
            }
            sumAt(0L)
            sumAt(maxOf(0L, size - chunk))
            return "%016x".format(hash) to size
        }
    }

    // ---------- Kurulum sihirbazı için (kaydedilmemiş bilgilerle) ----------

    fun listShares(l: SmbLogin): List<String> {
        val root = SmbFile("smb://${l.host}/", contextFor(l))
        return root.listFiles()
            .map { it.name.trimEnd('/') }
            .filter { it.isNotBlank() && !it.endsWith("$") }
            .sortedBy { it.lowercase() }
    }

    fun listDirs(l: SmbLogin, share: String, rel: String): List<String> {
        val f = SmbFile(shareUrl(l.host, share, rel, true), contextFor(l))
        return f.listFiles()
            .filter { runCatching { it.isDirectory }.getOrDefault(false) }
            .map { it.name.trimEnd('/') }
            .filter { !it.startsWith(".") && !it.startsWith("@") && !it.startsWith("#") && !it.endsWith("$") }
            .sortedBy { it.lowercase() }
    }

    fun netbiosName(ip: String): String? = runCatching {
        base.nameServiceClient.getNbtAllByAddress(ip).firstOrNull()?.hostName
    }.getOrNull()?.trim()?.takeIf { it.isNotBlank() && it != ip }

    companion object {
        fun uriFor(rel: String): Uri =
            Uri.Builder().scheme("smb").authority("nas").path("/" + rel.trim('/')).build()

        fun pathFromUri(uri: Uri): String = (uri.path ?: "").trimStart('/')

        /** Ana paylaşım dışındaki dosyalar için paylaşım adı adreste taşınır. */
        fun uriFor(rel: String, share: String?): Uri =
            if (share.isNullOrBlank()) uriFor(rel)
            else Uri.Builder().scheme("smb").authority("nas").path("/" + rel.trim('/'))
                .appendQueryParameter("share", share).build()

        fun shareFromUri(uri: Uri): String? = uri.getQueryParameter("share")

        /** Kullanıcıya anlaşılır hata mesajı. */
        fun friendly(e: Throwable): String {
            var t: Throwable? = e
            val chain = ArrayList<Throwable>()
            while (t != null && chain.size < 8) {
                chain += t; t = t.cause
            }
            val text = chain.joinToString(" | ") { (it.message ?: "") + " " + it.javaClass.simpleName }
            return when {
                chain.any { it is SmbAuthException } || text.contains("LOGON_FAILURE", true) ||
                    text.contains("Logon failure", true) -> "Kullanıcı adı veya şifre hatalı."
                text.contains("ACCESS_DENIED", true) || text.contains("Access is denied", true) ->
                    "Bu klasöre erişim izni yok. NAS'ta kullanıcıya okuma izni verin."
                text.contains("BAD_NETWORK_NAME", true) -> "Paylaşım bulunamadı."
                text.contains("OBJECT_NAME_NOT_FOUND", true) || text.contains("OBJECT_PATH_NOT_FOUND", true) ||
                    text.contains("cannot find", true) -> "Klasör bulunamadı."
                text.contains("ACCOUNT_DISABLED", true) || text.contains("guest", true) && text.contains("disabled", true) ->
                    "Misafir girişi kapalı; kullanıcı adı ve şifre ile deneyin."
                chain.any { it is SocketTimeoutException } || text.contains("timed out", true) || text.contains("timeout", true) ->
                    "Cihaz yanıt vermedi. Telefon ile NAS aynı Wi-Fi ağında mı?"
                chain.any { it is ConnectException || it is NoRouteToHostException } || text.contains("Connection refused", true) ->
                    "Cihaza bağlanılamadı. NAS açık mı ve SMB (dosya paylaşımı) etkin mi?"
                chain.any { it is UnknownHostException } -> "Adres çözülemedi. IP adresini girmeyi deneyin."
                else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            }
        }
    }
}
