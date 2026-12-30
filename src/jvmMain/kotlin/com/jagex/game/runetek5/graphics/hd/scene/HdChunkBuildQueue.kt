package com.jagex.game.runetek5.graphics.hd.scene

/**
 * Each chunk may have one outstanding build. Replacing its pending entities after a scene
 * change must not queue a second build that would overwrite the first with empty geometry.
 */
internal class HdChunkBuildQueue(private val capacity: Int) {
    private val chunks = IntArray(capacity)
    private val queued = BooleanArray(capacity)
    private var head = 0
    private var size = 0

    fun isEmpty(): Boolean = size == 0

    fun offer(chunk: Int): Boolean {
        if (queued[chunk]) {
            return false
        }
        chunks[(head + size) % capacity] = chunk
        queued[chunk] = true
        size++
        return true
    }

    fun poll(): Int {
        check(size > 0)
        val chunk = chunks[head]
        head = (head + 1) % capacity
        size--
        queued[chunk] = false
        return chunk
    }

    fun sortByDistance(centreX: Int, centreZ: Int, grid: Int) {
        val keys = LongArray(size)
        for (i in 0 until size) {
            val chunk = chunks[(head + i) % capacity]
            val dx = chunk / grid - centreX
            val dz = chunk % grid - centreZ
            keys[i] = ((dx * dx + dz * dz).toLong() shl 32) or chunk.toLong()
        }
        keys.sort()
        for (i in keys.indices) {
            chunks[(head + i) % capacity] = (keys[i] and 0xFFFFFFFFL).toInt()
        }
    }

    fun clear() {
        queued.fill(false)
        head = 0
        size = 0
    }
}
