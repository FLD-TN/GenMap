package com.dex.genmap.learn;

import com.dex.genmap.model.Grid;

/** A box of blocks (inclusive), e.g. the spawn or a no-build area of GenCore. */
public record Box(String id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    /** Whether the column of cell {@code cx, cz} shares a block column with the box. */
    public boolean touchesColumn(Grid g, int cx, int cz) {
        int x = g.minX(cx);
        int z = g.minZ(cz);
        return x + 15 >= minX && x <= maxX && z + 15 >= minZ && z <= maxZ;
    }

    /** Whether cell {@code cx, cy, cz} shares a block with the box. */
    public boolean touchesCell(Grid g, int cx, int cy, int cz) {
        int y = g.minY(cy);
        return touchesColumn(g, cx, cz) && y + 15 >= minY && y <= maxY;
    }
}
