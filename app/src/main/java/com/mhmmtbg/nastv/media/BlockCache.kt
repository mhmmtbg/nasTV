package com.mhmmtbg.nastv.media

/**
 * Uzak dosya için basit blok önbelleği: okumalar [blockSize] büyüklüğünde bloklara yuvarlanır,
 * son [maxBlocks] blok bellekte tutulur (LRU). Ağdaki gidiş-dönüş sayısını büyük ölçüde azaltır.
 * [fetch] (konum, tampon, bayt sayısı) -> okunan bayt.
 */
class BlockCache(
    private val length: Long,
    private val blockSize: Int,
    private val maxBlocks: Int,
    private val fetch: (Long, ByteArray, Int) -> Int,
) {
    private val blocks = object : LinkedHashMap<Long, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean = size > maxBlocks
    }
    var fetches = 0
        private set

    private fun block(index: Long): ByteArray {
        blocks[index]?.let { return it }
        val start = index * blockSize
        val n = minOf(blockSize.toLong(), length - start).toInt().coerceAtLeast(0)
        val buf = ByteArray(n)
        val got = if (n > 0) fetch(start, buf, n) else 0
        fetches++
        val data = if (got == n) buf else buf.copyOf(got.coerceAtLeast(0))
        blocks[index] = data
        return data
    }

    fun read(position: Long, out: ByteArray, offset: Int, size: Int): Int {
        if (position >= length || size <= 0) return -1
        var pos = position
        var written = 0
        val want = minOf(size.toLong(), length - position).toInt()
        while (written < want) {
            val idx = pos / blockSize
            val b = block(idx)
            val inBlock = (pos - idx * blockSize).toInt()
            if (inBlock >= b.size) break
            val n = minOf(b.size - inBlock, want - written)
            System.arraycopy(b, inBlock, out, offset + written, n)
            written += n
            pos += n
        }
        return if (written == 0) -1 else written
    }
}
