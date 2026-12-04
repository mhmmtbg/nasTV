package com.mhmmtbg.nastv.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.mhmmtbg.nastv.data.PersonalItem
import com.mhmmtbg.nastv.data.stableId
import com.mhmmtbg.nastv.library.LibraryRepository
import com.mhmmtbg.nastv.player.MemoryBudget
import com.mhmmtbg.nastv.smb.SmbManager
import jcifs.smb.SmbRandomAccessFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Bir SMB dosyasını MediaMetadataRetriever'a rastgele erişimli kaynak olarak verir.
 * Çözücü çok sayıda küçük okuma yapar; her biri ağda ayrı bir gidiş-dönüş olmasın diye
 * dosya 256 KB'lık bloklar halinde okunup son birkaç blok bellekte tutulur.
 */
internal class SmbMediaSource(private val raf: SmbRandomAccessFile) : MediaDataSource() {
    private val len = raf.length()
    override fun getSize(): Long = len
    private val cache = BlockCache(len, 256 * 1024, 12) { pos, buf, n ->
        raf.seek(pos)
        var total = 0
        while (total < n) {
            val r = raf.read(buf, total, n - total)
            if (r <= 0) break
            total += r
        }
        total
    }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        cache.read(position, buffer, offset, size)

    override fun close() {
        runCatching { raf.close() }
    }
}

/**
 * Kişisel fotoğraf/videolar için küçük resim ve tam boy önbellek.
 * Küçük resimler bir kez üretilir; cihazda ve NAS'taki .nastv/thumbs içinde saklanır,
 * böylece TV ve telefon aynı küçük resmi yeniden üretmez.
 */
class PersonalMedia(
    context: Context,
    private val smb: SmbManager,
    private val repo: LibraryRepository,
) {
    private val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val fullDir = File(context.cacheDir, "full").apply { mkdirs() }
    private val sem = Semaphore(if (MemoryBudget.lowRam(context)) 3 else 4)
    private val prefetchSem = Semaphore(1)

    /** NAS'ta hazır bulunan küçük resimlerin adları (her dosya için ayrı ayrı sormamak için bir kez listelenir). */
    @Volatile private var nasIndex: Set<String>? = null
    private val indexLock = Mutex()

    private suspend fun nasHas(name: String): Boolean {
        val idx = nasIndex ?: indexLock.withLock {
            nasIndex ?: runCatching { smb.list(repo.nasThumbDir()).map { it.name }.toHashSet() }
                .getOrElse { HashSet() }.also { nasIndex = it }
        }
        return name in idx
    }

    /** Kişisel bölüm açılınca çağrılır: NAS dizini yeniden okunur (başka cihazın ürettikleri görünsün). */
    fun refreshIndex() { nasIndex = null }

    /** Ekranda olmayanların küçük resimlerini sırayla arka planda hazırlar (görünenler önceliklidir). */
    suspend fun prefetch(items: List<PersonalItem>) {
        for (p in items) {
            if (cachedThumb(p) != null) continue
            prefetchSem.withPermit { runCatching { thumb(p) } }
        }
    }
    private val fullLock = Mutex()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun keyOf(p: PersonalItem) = stableId("t:${p.share}/${p.path}:${p.size}:${p.modified}")

    /** Varsa hazır küçük resim dosyası (bellekten/diskten, ağsız). */
    fun cachedThumb(p: PersonalItem): File? = File(thumbDir, keyOf(p) + ".jpg").takeIf { it.exists() && it.length() > 0 }

    suspend fun thumb(p: PersonalItem): File? = withContext(Dispatchers.IO) {
        val key = keyOf(p)
        val local = File(thumbDir, "$key.jpg")
        if (local.exists() && local.length() > 0) return@withContext local
        val lock = locks.getOrPut(key) { Mutex() }
        lock.withLock {
            if (local.exists() && local.length() > 0) return@withLock local
            sem.withPermit {
                // 1) Başka bir cihaz üretmiş olabilir
                val nasRel = repo.nasThumbDir() + "/$key.jpg"
                if (nasHas("$key.jpg")) runCatching { smb.readBytesOrNull(nasRel) }.getOrNull()?.let {
                    if (it.isNotEmpty()) {
                        local.writeBytes(it)
                        return@withPermit local
                    }
                }
                // 2) Üret
                val made = runCatching { if (p.video) videoThumb(p) else photoThumb(p) }.getOrNull()
                    ?: return@withPermit null
                val (bmp, meta) = made
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                bmp.recycle()
                val bytes = out.toByteArray()
                local.writeBytes(bytes)
                repo.updatePersonalMeta(p.id, meta.taken, meta.w, meta.h, meta.dur, key)
                bg.launch {
                    runCatching {
                        smb.ensureDir(repo.nasThumbDir())
                        smb.writeFile(nasRel, bytes)
                    }
                }
                local
            }
        }
    }

    private data class Meta(val taken: Long?, val w: Int?, val h: Int?, val dur: Long?)

    private fun scaleDown(src: Bitmap, max: Int): Bitmap {
        val s = max.toFloat() / maxOf(src.width, src.height)
        if (s >= 1f) return src
        val out = Bitmap.createScaledBitmap(src, (src.width * s).toInt().coerceAtLeast(1), (src.height * s).toInt().coerceAtLeast(1), true)
        if (out !== src) src.recycle()
        return out
    }

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return src
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (out !== src) src.recycle()
        return out
    }

    private val exifDate = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)

    private fun photoThumb(p: PersonalItem): Pair<Bitmap, Meta> {
        var taken: Long? = null
        var rotation = 0
        var w: Int? = null
        var h: Int? = null
        var bmp: Bitmap? = null
        // Önce EXIF içindeki gömülü küçük resim (dosyanın yalnızca başı okunur)
        runCatching {
            BufferedInputStream(smb.openInputIn(p.share, p.path), 64 * 1024).use { ins ->
                val exif = ExifInterface(ins)
                rotation = exif.rotationDegrees
                taken = (exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME))
                    ?.let { d -> runCatching { exifDate.parse(d)?.time }.getOrNull() }
                w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0).takeIf { it > 0 }
                h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0).takeIf { it > 0 }
                if (exif.hasThumbnail()) bmp = exif.thumbnailBitmap
            }
        }
        val thumb = bmp?.takeIf { it.width >= 120 } ?: run {
            // Gömülü küçük resim yoksa: tüm dosyayı oku, küçülterek çöz
            val bytes = smb.readAllIn(p.share, p.path, 60 * 1024 * 1024)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (w == null) w = bounds.outWidth.takeIf { it > 0 }
            if (h == null) h = bounds.outHeight.takeIf { it > 0 }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 480) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IllegalStateException("Çözülemedi")
        }
        return rotate(scaleDown(thumb, 480), rotation) to Meta(taken, w, h, null)
    }

    private val mmrDate = SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun videoThumb(p: PersonalItem): Pair<Bitmap, Meta> {
        val raf = smb.openRandomAccess(p.path, p.share)
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(SmbMediaSource(raf))
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            val taken = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                ?.let { d -> runCatching { mmrDate.parse(d.take(15))?.time }.getOrNull() }
                ?.takeIf { it > 946_684_800_000L } // 2000 öncesi = geçersiz tarih
            val at = ((dur ?: 0L) / 10).coerceIn(0L, 1_000L) * 1000
            val frame = if (Build.VERSION.SDK_INT >= 27) {
                mmr.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
            } else {
                mmr.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: throw IllegalStateException("Kare alınamadı")
            return scaleDown(frame, 480) to Meta(taken, w, h, dur)
        } finally {
            runCatching { mmr.release() }
            runCatching { raf.close() }
        }
    }

    /** Görüntüleyici için fotoğrafın tam boy kopyası (cihaz önbelleğinde, en fazla 40 dosya). */
    suspend fun fullPhoto(p: PersonalItem): File? = withContext(Dispatchers.IO) {
        val ext = p.name.substringAfterLast('.', "jpg").lowercase()
        val f = File(fullDir, keyOf(p) + "." + ext)
        if (f.exists() && f.length() > 0) {
            f.setLastModified(System.currentTimeMillis())
            return@withContext f
        }
        val bytes = runCatching { smb.readAllIn(p.share, p.path, 80 * 1024 * 1024) }.getOrNull() ?: return@withContext null
        fullLock.withLock {
            val tmp = File(fullDir, f.name + ".tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(f)
            val files = fullDir.listFiles()?.filter { !it.name.endsWith(".tmp") }?.sortedByDescending { it.lastModified() } ?: emptyList()
            files.drop(40).forEach { it.delete() }
        }
        f
    }
}
