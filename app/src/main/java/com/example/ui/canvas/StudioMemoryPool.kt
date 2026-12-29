package com.example.ui.canvas

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Memory-bounded, thread-safe primitive array pool for high-frequency raster, SDF,
 * Guided Filter, GIF quantization, and color-grading passes.
 *
 * Cuts peak heap churn and Stop-The-World GC pauses on large artboards by reusing
 * scratch `IntArray`, `FloatArray`, `DoubleArray`, and `ByteArray` buffers while
 * strictly capping total pooled RAM to [MAX_POOL_BYTES].
 */
object StudioMemoryPool {

    const val MAX_POOL_BYTES: Long = 16L * 1024L * 1024L // 16 MB hard ceiling
    private const val MAX_SINGLE_BUFFER_BYTES: Long = 4L * 1024L * 1024L // 4 MB max single buffer
    private const val MAX_OVERALLOCATION_RATIO = 1.5f

    private val lock = Any()
    private val intPool = ArrayList<IntArray>(16)
    private val floatPool = ArrayList<FloatArray>(16)
    private val doublePool = ArrayList<DoubleArray>(8)
    private val bytePool = ArrayList<ByteArray>(8)

    private val pooledBytes = AtomicLong(0L)
    private val intHits = AtomicInteger(0)
    private val intMisses = AtomicInteger(0)
    private val floatHits = AtomicInteger(0)
    private val floatMisses = AtomicInteger(0)
    private val doubleHits = AtomicInteger(0)
    private val doubleMisses = AtomicInteger(0)
    private val byteHits = AtomicInteger(0)
    private val byteMisses = AtomicInteger(0)

    data class PoolStats(
        val pooledBytes: Long,
        val intHits: Int,
        val intMisses: Int,
        val floatHits: Int,
        val floatMisses: Int,
        val doubleHits: Int,
        val doubleMisses: Int,
        val byteHits: Int,
        val byteMisses: Int
    ) {
        val totalHits: Int get() = intHits + floatHits + doubleHits + byteHits
        val totalMisses: Int get() = intMisses + floatMisses + doubleMisses + byteMisses
    }

    fun getStats(): PoolStats = PoolStats(
        pooledBytes = pooledBytes.get(),
        intHits = intHits.get(),
        intMisses = intMisses.get(),
        floatHits = floatHits.get(),
        floatMisses = floatMisses.get(),
        doubleHits = doubleHits.get(),
        doubleMisses = doubleMisses.get(),
        byteHits = byteHits.get(),
        byteMisses = byteMisses.get()
    )

    fun obtainIntArray(minSize: Int, zeroFill: Boolean = false): IntArray {
        val req = minSize.coerceAtLeast(1)
        val maxAccept = (req * MAX_OVERALLOCATION_RATIO).toInt().coerceAtLeast(req + 256)
        val found: IntArray? = synchronized(lock) {
            var bestIdx = -1
            var bestLen = Int.MAX_VALUE
            for (i in intPool.indices) {
                val len = intPool[i].size
                if (len in req..maxAccept && len < bestLen) {
                    bestLen = len
                    bestIdx = i
                    if (len == req) break
                }
            }
            if (bestIdx >= 0) {
                val arr = intPool.removeAt(bestIdx)
                pooledBytes.addAndGet(-(arr.size.toLong() * 4L))
                arr
            } else null
        }
        return if (found != null) {
            intHits.incrementAndGet()
            if (zeroFill) found.fill(0, 0, req)
            found
        } else {
            intMisses.incrementAndGet()
            IntArray(req)
        }
    }

    fun recycleIntArray(buffer: IntArray?) {
        if (buffer == null || buffer.isEmpty()) return
        val bytes = buffer.size.toLong() * 4L
        if (bytes > MAX_SINGLE_BUFFER_BYTES) return
        synchronized(lock) {
            if (pooledBytes.get() + bytes > MAX_POOL_BYTES) {
                evictOldestLocked(bytes)
            }
            if (pooledBytes.get() + bytes <= MAX_POOL_BYTES) {
                intPool.add(buffer)
                pooledBytes.addAndGet(bytes)
            }
        }
    }

    inline fun <T> withIntArray(minSize: Int, zeroFill: Boolean = false, block: (IntArray) -> T): T {
        val buf = obtainIntArray(minSize, zeroFill)
        return try {
            block(buf)
        } finally {
            recycleIntArray(buf)
        }
    }

    fun obtainFloatArray(minSize: Int, zeroFill: Boolean = false): FloatArray {
        val req = minSize.coerceAtLeast(1)
        val maxAccept = (req * MAX_OVERALLOCATION_RATIO).toInt().coerceAtLeast(req + 256)
        val found: FloatArray? = synchronized(lock) {
            var bestIdx = -1
            var bestLen = Int.MAX_VALUE
            for (i in floatPool.indices) {
                val len = floatPool[i].size
                if (len in req..maxAccept && len < bestLen) {
                    bestLen = len
                    bestIdx = i
                    if (len == req) break
                }
            }
            if (bestIdx >= 0) {
                val arr = floatPool.removeAt(bestIdx)
                pooledBytes.addAndGet(-(arr.size.toLong() * 4L))
                arr
            } else null
        }
        return if (found != null) {
            floatHits.incrementAndGet()
            if (zeroFill) found.fill(0f, 0, req)
            found
        } else {
            floatMisses.incrementAndGet()
            FloatArray(req)
        }
    }

    fun recycleFloatArray(buffer: FloatArray?) {
        if (buffer == null || buffer.isEmpty()) return
        val bytes = buffer.size.toLong() * 4L
        if (bytes > MAX_SINGLE_BUFFER_BYTES) return
        synchronized(lock) {
            if (pooledBytes.get() + bytes > MAX_POOL_BYTES) {
                evictOldestLocked(bytes)
            }
            if (pooledBytes.get() + bytes <= MAX_POOL_BYTES) {
                floatPool.add(buffer)
                pooledBytes.addAndGet(bytes)
            }
        }
    }

    inline fun <T> withFloatArray(minSize: Int, zeroFill: Boolean = false, block: (FloatArray) -> T): T {
        val buf = obtainFloatArray(minSize, zeroFill)
        return try {
            block(buf)
        } finally {
            recycleFloatArray(buf)
        }
    }

    fun obtainDoubleArray(minSize: Int, zeroFill: Boolean = false): DoubleArray {
        val req = minSize.coerceAtLeast(1)
        val maxAccept = (req * MAX_OVERALLOCATION_RATIO).toInt().coerceAtLeast(req + 256)
        val found: DoubleArray? = synchronized(lock) {
            var bestIdx = -1
            var bestLen = Int.MAX_VALUE
            for (i in doublePool.indices) {
                val len = doublePool[i].size
                if (len in req..maxAccept && len < bestLen) {
                    bestLen = len
                    bestIdx = i
                    if (len == req) break
                }
            }
            if (bestIdx >= 0) {
                val arr = doublePool.removeAt(bestIdx)
                pooledBytes.addAndGet(-(arr.size.toLong() * 8L))
                arr
            } else null
        }
        return if (found != null) {
            doubleHits.incrementAndGet()
            if (zeroFill) found.fill(0.0, 0, req)
            found
        } else {
            doubleMisses.incrementAndGet()
            DoubleArray(req)
        }
    }

    fun recycleDoubleArray(buffer: DoubleArray?) {
        if (buffer == null || buffer.isEmpty()) return
        val bytes = buffer.size.toLong() * 8L
        if (bytes > MAX_SINGLE_BUFFER_BYTES) return
        synchronized(lock) {
            if (pooledBytes.get() + bytes > MAX_POOL_BYTES) {
                evictOldestLocked(bytes)
            }
            if (pooledBytes.get() + bytes <= MAX_POOL_BYTES) {
                doublePool.add(buffer)
                pooledBytes.addAndGet(bytes)
            }
        }
    }

    inline fun <T> withDoubleArray(minSize: Int, zeroFill: Boolean = false, block: (DoubleArray) -> T): T {
        val buf = obtainDoubleArray(minSize, zeroFill)
        return try {
            block(buf)
        } finally {
            recycleDoubleArray(buf)
        }
    }

    fun obtainByteArray(minSize: Int, zeroFill: Boolean = false): ByteArray {
        val req = minSize.coerceAtLeast(1)
        val maxAccept = (req * MAX_OVERALLOCATION_RATIO).toInt().coerceAtLeast(req + 256)
        val found: ByteArray? = synchronized(lock) {
            var bestIdx = -1
            var bestLen = Int.MAX_VALUE
            for (i in bytePool.indices) {
                val len = bytePool[i].size
                if (len in req..maxAccept && len < bestLen) {
                    bestLen = len
                    bestIdx = i
                    if (len == req) break
                }
            }
            if (bestIdx >= 0) {
                val arr = bytePool.removeAt(bestIdx)
                pooledBytes.addAndGet(-arr.size.toLong())
                arr
            } else null
        }
        return if (found != null) {
            byteHits.incrementAndGet()
            if (zeroFill) found.fill(0, 0, req)
            found
        } else {
            byteMisses.incrementAndGet()
            ByteArray(req)
        }
    }

    fun recycleByteArray(buffer: ByteArray?) {
        if (buffer == null || buffer.isEmpty()) return
        val bytes = buffer.size.toLong()
        if (bytes > MAX_SINGLE_BUFFER_BYTES) return
        synchronized(lock) {
            if (pooledBytes.get() + bytes > MAX_POOL_BYTES) {
                evictOldestLocked(bytes)
            }
            if (pooledBytes.get() + bytes <= MAX_POOL_BYTES) {
                bytePool.add(buffer)
                pooledBytes.addAndGet(bytes)
            }
        }
    }

    private fun evictOldestLocked(neededBytes: Long) {
        while (pooledBytes.get() + neededBytes > MAX_POOL_BYTES) {
            when {
                doublePool.isNotEmpty() -> {
                    val b = doublePool.removeAt(0)
                    pooledBytes.addAndGet(-(b.size.toLong() * 8L))
                }
                floatPool.isNotEmpty() -> {
                    val b = floatPool.removeAt(0)
                    pooledBytes.addAndGet(-(b.size.toLong() * 4L))
                }
                intPool.isNotEmpty() -> {
                    val b = intPool.removeAt(0)
                    pooledBytes.addAndGet(-(b.size.toLong() * 4L))
                }
                bytePool.isNotEmpty() -> {
                    val b = bytePool.removeAt(0)
                    pooledBytes.addAndGet(-b.size.toLong())
                }
                else -> break
            }
        }
    }

    fun trimAll(resetStats: Boolean = false) {
        synchronized(lock) {
            intPool.clear()
            floatPool.clear()
            doublePool.clear()
            bytePool.clear()
            pooledBytes.set(0L)
        }
        if (resetStats) {
            intHits.set(0); intMisses.set(0)
            floatHits.set(0); floatMisses.set(0)
            doubleHits.set(0); doubleMisses.set(0)
            byteHits.set(0); byteMisses.set(0)
        }
    }
}
