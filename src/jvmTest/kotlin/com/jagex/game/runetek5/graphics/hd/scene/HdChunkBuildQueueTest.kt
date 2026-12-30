package com.jagex.game.runetek5.graphics.hd.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HdChunkBuildQueueTest {
    @Test
    fun dirtyRoomAlreadyQueuedDoesNotBuildTwice() {
        val queue = HdChunkBuildQueue(16)
        assertTrue(queue.offer(5))
        assertTrue(queue.offer(6))
        // During the initial region build, the server replaces the room's locs.
        repeat(20) {
            assertFalse(queue.offer(5))
        }
        queue.sortByDistance(1, 1, 4)
        assertEquals(5, queue.poll())
        assertEquals(6, queue.poll())
        assertTrue(queue.isEmpty())
    }

    @Test
    fun dirtyRoomCanRebuildAfterItWasDrawn() {
        val queue = HdChunkBuildQueue(4)
        assertTrue(queue.offer(2))
        assertEquals(2, queue.poll())
        assertTrue(queue.offer(2))
        assertEquals(2, queue.poll())
        assertTrue(queue.isEmpty())
    }

    @Test
    fun fullQueueCannotOverwriteOtherRoomsWhenDirty() {
        val queue = HdChunkBuildQueue(4)
        for (chunk in 0..3) {
            assertTrue(queue.offer(chunk))
        }
        repeat(10) {
            for (chunk in 0..3) {
                assertFalse(queue.offer(chunk))
            }
        }
        assertEquals(0, queue.poll())
        assertTrue(queue.offer(0))
        queue.sortByDistance(1, 1, 2)
        assertEquals(listOf(3, 1, 2, 0), List(4) { queue.poll() })
        assertTrue(queue.isEmpty())
    }

    @Test
    fun loadingANewRegionClearsTheQueue() {
        val queue = HdChunkBuildQueue(4)
        assertTrue(queue.offer(1))
        queue.clear()
        assertTrue(queue.isEmpty())
        assertTrue(queue.offer(1))
        assertEquals(1, queue.poll())
    }
}
