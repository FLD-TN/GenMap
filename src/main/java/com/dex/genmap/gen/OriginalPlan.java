package com.dex.genmap.gen;

import com.dex.genmap.learn.BlockSource;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Piece;
import com.dex.genmap.model.Transform;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Owner 01/12/2026 ({@code /genmap restore}, {@code weekly-mode: original}): the template map exactly as it is, its
 * own colours, nothing moved or turned. Every cell of the play area outside the untouched columns (spawn) gets the
 * template's blocks of that cell, or air where the template has none (what players built goes away).
 */
public final class OriginalPlan {

    private OriginalPlan() {
    }

    public static Plan build(Library lib, BlockSource template) throws IOException {
        Grid g = lib.grid();
        Map<Long, Piece.Builder> builders = new HashMap<>();
        template.forEach(g.minX(lib.cx0()), g.minZ(lib.cz0()), g.minX(lib.cx1()) + 15, g.minZ(lib.cz1()) + 15,
                g.minY(lib.ground()), g.minY(lib.top()) + 15, (x, y, z, state) -> {
                    int cx = g.cellX(x);
                    int cz = g.cellZ(z);
                    if (lib.untouched().contains(Grid.column(cx, cz))) return;
                    int cy = g.cellY(y);
                    builders.computeIfAbsent(Grid.key(cx, cy, cz), k -> new Piece.Builder())
                            .set(x - g.minX(cx), y - g.minY(cy), z - g.minZ(cz), state);
                });
        Map<Long, Plan.Placement> cells = new HashMap<>();
        for (int cx = lib.cx0(); cx <= lib.cx1(); cx++) {
            for (int cz = lib.cz0(); cz <= lib.cz1(); cz++) {
                if (lib.untouched().contains(Grid.column(cx, cz))) continue;
                for (int cy = lib.ground(); cy <= lib.top(); cy++) {
                    long k = Grid.key(cx, cy, cz);
                    Piece.Builder b = builders.get(k);
                    cells.put(k, b == null ? Plan.EMPTY : new Plan.Placement(b.build(), Transform.NONE, true));
                }
            }
        }
        return new Plan(0L, lib, cells, 0);
    }
}
