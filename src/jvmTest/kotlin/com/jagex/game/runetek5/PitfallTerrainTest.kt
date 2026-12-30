package com.jagex.game.runetek5

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PitfallTerrainTest {
    private val tiles = Array(8) { IntArray(8) { 13689 } }

    private fun hidden(x: Int, z: Int) = PitfallTerrain.isThronePit(x, z, 8, 8) { tx, tz -> tiles[tx][tz] }

    private fun open(x: Int, z: Int) {
        for (dx in 0..1) for (dz in 0..1) tiles[x + dx][z + dz] = 6521
    }

    @Test
    fun fourOpenPitTilesHideOnlyTheirOwnTerrain() {
        open(3, 3)
        for (x in 0..7) for (z in 0..7) {
            if (x in 3..4 && z in 3..4) assertTrue(hidden(x, z)) else assertFalse(hidden(x, z))
        }
    }

    @Test
    fun replacingNativePitAutomaticallyRestoresFloor() {
        open(3, 3)
        assertTrue(hidden(3, 3))
        tiles[3][3] = 13689
        for (x in 3..4) for (z in 3..4) assertFalse(hidden(x, z))
    }

    @Test
    fun unrelatedSinglePitAndIncompleteGroupsKeepTerrain() {
        tiles[2][2] = 6521
        tiles[2][3] = 6521
        tiles[3][2] = 6521
        tiles[3][3] = 6522
        for (x in 2..3) for (z in 2..3) assertFalse(hidden(x, z))
    }

    @Test
    fun sceneEdgesDoNotReadOutsideBounds() {
        open(0, 0)
        open(6, 6)
        assertTrue(hidden(0, 0))
        assertTrue(hidden(7, 7))
        assertFalse(hidden(-1, 0))
        assertFalse(hidden(8, 7))
        assertFalse(hidden(0, -1))
        assertFalse(hidden(7, 8))
    }
}
