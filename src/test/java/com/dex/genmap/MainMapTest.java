package com.dex.genmap;

import com.dex.genmap.gen.Plan;
import com.dex.genmap.gen.Planner;
import com.dex.genmap.gen.Procedural;
import com.dex.genmap.learn.BlockSource;
import com.dex.genmap.learn.Box;
import com.dex.genmap.learn.Learner;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.LibraryIO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The real map Main (GenPvP-Minerua/Main, kept out of the repo; on chunks since 17/11/2026: grid 0 0 0, ground y 79):
 * learn it with the numbers of GenCore's config and plan a few weeks. Skipped when the folder is not there.
 */
class MainMapTest {

    static final File MAIN = new File("../Main");

    static Learner.Spec spec() {
        // map Main on chunks (17/11/2026): grid 0 0 0, ground y 79, play area of GenCore config.yml
        List<Box> untouched = List.of(new Box("spawn", -32, -64, -16, 15, 320, 31),
                new Box("spawn-ring", -48, -64, -32, 31, 320, 47));
        List<Box> areas = List.of(new Box("koth", -32, -64, -112, 15, 320, -65),
                new Box("road-north", -16, -64, -64, -1, 95, -33), new Box("road-south", -16, -64, 48, -1, 95, 271),
                new Box("road-west", -272, -64, 0, -49, 95, 15), new Box("road-east", 32, -64, 0, 255, 95, 15),
                new Box("road-north-far", -16, -64, -256, -1, 95, -113));
        return new Learner.Spec(new Grid(0, 0, 0), -272, -256, 255, 271, 207, 79, untouched, areas, 30,
                s -> s.startsWith("minecraft:bedrock") || s.startsWith("minecraft:barrier"));
    }

    static Planner.Spec plannerSpec() {
        Procedural.Spec shells = new Procedural.Spec(new int[]{0, 5, 10, 25, 30, 30}, 0.85, 0, 0, 0.08, 2, 4,
                "minecraft:lime_terracotta", "minecraft:lime_concrete", "minecraft:cyan_terracotta");
        return new Planner.Spec(0.3, true, true, true, 1, 400, Map.of(), shells);
    }

    @Test
    void facesOfTheRealMap() throws Exception {
        Assumptions.assumeTrue(new File(MAIN, "region").isDirectory(), "map Main not here");
        Library lib = new Learner().learn(spec(), BlockSource.regionFolder(MAIN));
        com.dex.genmap.gen.FaceBook book = com.dex.genmap.gen.FaceBook.learn(lib.pieces(), "minecraft:lime_terracotta",
                "minecraft:lime_concrete");
        int plain = 0;
        long concrete = 0;
        for (int i = 0; i < book.size(); i++) {
            int c = 0;
            for (int u = 1; u <= 14; u++) for (int v = 1; v <= 14; v++) if (book.concrete(i, 0, u, v)) c++;
            if (c == 0 || c == 196) plain++;
            concrete += c;
        }
        System.out.println("faces " + book.size() + " (of " + lib.pieces().size() * 6 + "), plain " + plain
                + ", concrete " + Math.round(100.0 * concrete / Math.max(1, book.size() * 196L)) + "%");
        StringBuilder sb = new StringBuilder();
        for (int v = 1; v <= 14; v++) {
            for (int f = 0; f < 4; f++) {
                int i = (f * 97 + 13) % book.size();
                for (int u = 1; u <= 14; u++) sb.append(book.concrete(i, 0, u, v) ? '#' : '.');
                sb.append("   ");
            }
            sb.append('\n');
        }
        System.out.print(sb);
        assertTrue(book.size() > 100);
    }

    @Test
    void learnAndPlanTheRealMap() throws Exception {
        Assumptions.assumeTrue(new File(MAIN, "region").isDirectory(), "map Main not here");
        long t0 = System.currentTimeMillis();
        Learner learner = new Learner();
        Library lib = learner.learn(spec(), BlockSource.regionFolder(MAIN));
        long t1 = System.currentTimeMillis();
        Learner.Report r = learner.report();
        System.out.println("learn " + (t1 - t0) + " ms: " + r);
        System.out.println("cells x " + lib.cx0() + ".." + lib.cx1() + " z " + lib.cz0() + ".." + lib.cz1()
                + " layers " + lib.ground() + ".." + lib.top());
        for (int i = 0; i < lib.occ().length; i++) {
            System.out.printf("layer %d (y %d): occ %.2f, above cube %.2f, above empty %.2f%n", lib.ground() + i,
                    lib.grid().minY(lib.ground() + i), lib.occ()[i], lib.occAbove()[i], lib.occAboveEmpty()[i]);
        }
        System.out.println("skeleton " + lib.skeleton().size() + ", untouched columns " + lib.untouched().size()
                + ", pit columns " + lib.pitColumns().size() + ", plain ground " + lib.plainGround().size());
        assertEquals(33, lib.cx1() - lib.cx0() + 1);
        assertEquals(33, lib.cz1() - lib.cz0() + 1);
        assertEquals(25, lib.untouched().size(), "spawn 3x3 + ring of 16");
        assertEquals(18, lib.originalPits().size(), "18 sunken cubes");
        assertEquals(5, lib.pits().size(), "4 groups of 4 + 1 pair");
        assertTrue(r.pieces() > 1000, "about 1.700 pieces");

        File out = File.createTempFile("genmap", ".bin");
        out.deleteOnExit();
        LibraryIO.save(lib, out);
        Library back = LibraryIO.load(out);
        System.out.println("library file " + out.length() / 1024 + " KB");
        assertEquals(lib.pieces().size(), back.pieces().size());
        assertEquals(lib.skeleton().size(), back.skeleton().size());

        assertTrue(back.spawnCells().size() > 20, "spawn kept for previews");
        Plan withSpawn = Planner.plan(back, 42L, plannerSpec(), true);
        for (long k : back.spawnCells().keySet()) assertTrue(withSpawn.cells().get(k).exact());
        Plan a = Planner.plan(back, 42L, plannerSpec());
        long t2 = System.currentTimeMillis();
        Plan b = Planner.plan(back, 42L, plannerSpec());
        System.out.println("plan " + (System.currentTimeMillis() - t2) + " ms, cells " + a.cells().size()
                + ", pit cells " + a.pitsPlaced());
        assertEquals(18, a.pitsPlaced(), "every pit group found a place");
        assertEquals(a.cells().size(), b.cells().size());
        // same seed = same map (learned pieces are the same objects; random shells compared by their blocks)
        for (Map.Entry<Long, Plan.Placement> e : a.cells().entrySet()) {
            Plan.Placement x = e.getValue();
            Plan.Placement y = b.cells().get(e.getKey());
            assertEquals(x.transform(), y.transform());
            if (x.piece() == null || y.piece() == null) {
                assertEquals(x.piece() == null, y.piece() == null);
            } else {
                assertTrue(java.util.Arrays.equals(x.piece().blocks(), y.piece().blocks()));
            }
        }
        // spawn columns never written
        for (long col : back.untouched()) {
            for (int cy = back.ground(); cy <= back.top(); cy++) {
                assertFalse(a.cells().containsKey(Grid.key(Grid.keyX(col), cy, Grid.keyZ(col))));
            }
        }
        int cubes = 0;
        for (Plan.Placement p : a.cells().values()) if (p.piece() != null && p.piece().solidCount() >= 30) cubes++;
        System.out.println("cubes in the plan (incl. ground / skeleton): " + cubes);
        Plan c = Planner.plan(back, 7L, plannerSpec());
        int diff = 0;
        for (Map.Entry<Long, Plan.Placement> e : a.cells().entrySet()) {
            if (e.getValue().piece() != c.cells().get(e.getKey()).piece()) diff++;
        }
        System.out.println("cells that differ between seed 42 and 7: " + diff);
        assertTrue(diff > 1000, "another seed, another map");
    }
}
