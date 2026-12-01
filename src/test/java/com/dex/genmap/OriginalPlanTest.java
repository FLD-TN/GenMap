package com.dex.genmap;

import com.dex.genmap.gen.OriginalPlan;
import com.dex.genmap.gen.Plan;
import com.dex.genmap.learn.BlockSource;
import com.dex.genmap.learn.Learner;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Piece;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** /genmap restore on the real map Main: every block of the play area (outside spawn) is the template's own block. */
class OriginalPlanTest {

    @Test
    void originalIsTheTemplate() throws Exception {
        File main = MainMapTest.MAIN;
        Assumptions.assumeTrue(new File(main, "region").isDirectory(), "map Main not here");
        BlockSource src = BlockSource.regionFolder(main);
        Library lib = new Learner().learn(MainMapTest.spec(), src);
        Plan plan = OriginalPlan.build(lib, src);
        Grid g = lib.grid();
        Map<Long, String> real = new HashMap<>();
        int x0 = g.minX(lib.cx0());
        int z0 = g.minZ(lib.cz0());
        int y0 = plan.minY();
        src.forEach(g.minX(lib.cx0()), g.minZ(lib.cz0()), g.minX(lib.cx1()) + 15, g.minZ(lib.cz1()) + 15,
                plan.minY(), plan.maxY(), (x, y, z, s) -> {
                    if (Math.floorMod(x - x0, 3) == 0 && Math.floorMod(z - z0, 3) == 0 && Math.floorMod(y - y0, 2) == 0) {
                        real.put(key(x, y, z), s);
                    }
                });
        int checked = 0;
        int spawn = 0;
        for (int x = g.minX(lib.cx0()); x <= g.minX(lib.cx1()) + 15; x += 3) {
            for (int z = g.minZ(lib.cz0()); z <= g.minZ(lib.cz1()) + 15; z += 3) {
                for (int y = plan.minY(); y <= plan.maxY(); y += 2) {
                    Plan.Placement p = plan.placement(x, y, z);
                    if (lib.untouched().contains(Grid.column(g.cellX(x), g.cellZ(z)))) {
                        assertNull(p);
                        spawn++;
                        continue;
                    }
                    String want = real.getOrDefault(key(x, y, z), Piece.AIR);
                    String got = plan.sourceState(p, x, y, z);
                    assertEquals(Piece.isAir(want) ? Piece.AIR : want, Piece.isAir(got) ? Piece.AIR : got, x + " " + y + " " + z);
                    assertTrue(p == Plan.EMPTY || p.exact());
                    checked++;
                }
            }
        }
        System.out.println("original plan: " + plan.cells().size() + " cells, checked " + checked + " blocks, spawn " + spawn);
        assertTrue(checked > 100_000);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 30_000) << 40) | ((long) (y + 2048) << 28) | (z + 30_000);
    }
}
