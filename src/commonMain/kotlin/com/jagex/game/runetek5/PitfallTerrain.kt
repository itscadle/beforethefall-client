package com.jagex.game.runetek5

/**
 * The native Desert Treasure pitfall (6521, model 6268) used in the throne room has its textured
 * bottom 112 model units below ground. A solid house tile otherwise overwrites it in the depth
 * buffer. The four adjoining decoration tiles identify the open throne trapdoor, without changing
 * single pits elsewhere. Only the terrain surface is hidden; the original model and animation draw
 * normally. Replacing the objects closes the opening automatically on the next scene draw.
 */
internal object PitfallTerrain {
    private const val PITFALL = 6521

    inline fun isThronePit(x: Int, z: Int, width: Int, length: Int, groundLocId: (Int, Int) -> Int?): Boolean {
        if (x !in 0 until width || z !in 0 until length || groundLocId(x, z) != PITFALL) return false
        for (dx in intArrayOf(-1, 1)) {
            val adjacentX = x + dx
            if (adjacentX !in 0 until width || groundLocId(adjacentX, z) != PITFALL) continue
            for (dz in intArrayOf(-1, 1)) {
                val adjacentZ = z + dz
                if (adjacentZ !in 0 until length) continue
                if (groundLocId(x, adjacentZ) == PITFALL && groundLocId(adjacentX, adjacentZ) == PITFALL) return true
            }
        }
        return false
    }
}
