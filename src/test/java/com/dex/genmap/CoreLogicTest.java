package com.dex.genmap;

import com.dex.genmap.gen.Palette;
import com.dex.genmap.gen.Procedural;
import com.dex.genmap.learn.LearnerAccess;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Piece;
import com.dex.genmap.model.Transform;
import com.dex.genmap.region.RegionReader;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreLogicTest {

    @Test
    void gridAndKeys() {
        Grid g = new Grid(9, 4, 1);
        assertEquals(0, g.cellX(9));
        assertEquals(-1, g.cellX(8));
        assertEquals(84, g.minY(g.cellY(99)));
        long k = Grid.key(-17, 12, 16);
        assertEquals(-17, Grid.keyX(k));
        assertEquals(12, Grid.keyY(k));
        assertEquals(16, Grid.keyZ(k));
    }

    @Test
    void turningMatchesMinecraft() {
        // clockwise seen from above: the block at the north-west corner ends at the north-east corner
        Transform cw = new Transform(1, false);
        assertEquals(Piece.index(0, 3, 0), cw.source(15, 3, 0));
        assertEquals(Piece.index(0, 3, 15), cw.source(0, 3, 0));
        // mirror on x
        assertEquals(Piece.index(15, 0, 4), new Transform(0, true).source(0, 0, 4));
        // 4 turns = none
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, z = (i >> 4) & 15, y = i >> 8;
            int j = i;
            for (int r = 0; r < 4; r++) {
                int s = cw.source(j & 15, j >> 8, (j >> 4) & 15);
                j = s;
            }
            assertEquals(Piece.index(x, y, z), j);
        }
        // footprint of a 2 x 1 group turned once: 1 x 2
        int[] f = cw.footprint(1, 0, 2, 1);
        assertEquals(0, f[0]);
        assertEquals(1, f[1]);
        assertEquals(1, f[2]);
        assertEquals(2, f[3]);
    }

    static boolean faceFull(Piece p, int face) {
        for (int u = 1; u < 15; u++) {
            for (int v = 1; v < 15; v++) {
                String s = switch (face) {
                    case 0 -> p.state(u, 0, v);
                    case 1 -> p.state(u, 15, v);
                    case 2 -> p.state(u, v, 0);
                    case 3 -> p.state(u, v, 15);
                    case 4 -> p.state(0, v, u);
                    default -> p.state(15, v, u);
                };
                if (!Piece.isAir(s)) return true;
            }
        }
        return false;
    }

    @Test
    void randomShellsNeverHaveSixFaces() {
        Procedural.Spec s = new Procedural.Spec(new int[]{0, 5, 10, 25, 30, 30}, 0.85, 0.4, 0.3, 0.08, 2, 4,
                "minecraft:lime_terracotta", "minecraft:lime_concrete", "minecraft:cyan_terracotta");
        Random r = new Random(1);
        for (int i = 0; i < 500; i++) {
            Piece p = Procedural.make(r, s);
            int faces = 0;
            for (int f = 0; f < 6; f++) if (faceFull(p, f)) faces++;
            assertTrue(faces >= 1 && faces <= 5, "faces " + faces);
            for (String st : p.palette()) {
                assertTrue(st.equals(Piece.AIR) || Piece.isLight(st) || st.equals(s.wall()) || st.equals(s.trim())
                        || st.equals(s.accent()), st);
            }
        }
    }

    @Test
    void closedBoxIsDetected() {
        Piece.Builder b = new Piece.Builder();
        for (int i = 0; i < 4096; i++) {
            int x = i & 15, z = (i >> 4) & 15, y = i >> 8;
            if (x == 0 || x == 15 || y == 0 || y == 15 || z == 0 || z == 15) b.set(i, "minecraft:stone");
        }
        Piece closed = b.build();
        assertTrue(LearnerAccess.closed(closed));
        // one 2 x 2 hole in a wall opens it
        Piece.Builder o = closed.toBuilder();
        for (int y = 5; y <= 6; y++) for (int z = 5; z <= 6; z++) o.set(0, y, z, Piece.AIR);
        assertFalse(LearnerAccess.closed(o.build()));
        // a solid block of stone has no air inside: not "closed", kept
        Piece.Builder s = new Piece.Builder();
        for (int i = 0; i < 4096; i++) s.set(i, "minecraft:stone");
        assertFalse(LearnerAccess.closed(s.build()));
    }

    @Test
    void sectionIndexDecoding() {
        // 5 palette entries -> 4 bits, 16 entries per long
        long[] data = new long[256];
        data[0] = 0x3L | (0x4L << 4);
        RegionReader.Section sec = new RegionReader.Section(5, new String[]{"a", "b", "c", "d", "e"}, data);
        assertEquals("d", sec.state(0, 0, 0));
        assertEquals("e", sec.state(1, 0, 0));
        assertEquals("a", sec.state(2, 0, 0));
    }

    @Test
    void paletteChangesOnlyTheRoles() {
        Palette p = new Palette("x", "X", "minecraft:orange_terracotta", "minecraft:orange_concrete", "minecraft:red_terracotta");
        String a = "minecraft:lime_terracotta", b = "minecraft:lime_concrete", c = "minecraft:cyan_terracotta";
        assertEquals("minecraft:orange_terracotta", p.remap(a, a, b, c));
        assertEquals("minecraft:red_terracotta", p.remap(c, a, b, c));
        assertEquals("minecraft:blue_wool", p.remap("minecraft:blue_wool", a, b, c));
    }
}
