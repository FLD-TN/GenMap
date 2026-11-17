package com.dex.genmap;

import com.dex.genmap.gen.FacePaint;
import com.dex.genmap.gen.Palette;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacePaintTest {

    private static final Palette YELLOW = new Palette("vang", "Vàng", "minecraft:yellow_terracotta",
            "minecraft:yellow_concrete", "minecraft:cyan_terracotta");

    @Test
    void frameOnEdgesPatternInside() {
        FacePaint p = new FacePaint(0.03, FacePaint.defaultWeights());
        long seed = FacePaint.cellSeed(42, 7);
        assertEquals("minecraft:cyan_terracotta", p.state(seed, 0, 0, 5, YELLOW));
        assertEquals("minecraft:cyan_terracotta", p.state(seed, 15, 9, 15, YELLOW));
        assertNull(p.state(seed, 5, 5, 5, YELLOW), "inside the cube: palette remap");
        String face = p.state(seed, 0, 5, 5, YELLOW);
        assertTrue(face.equals(YELLOW.a()) || face.equals(YELLOW.b()));
        assertEquals(face, p.state(seed, 0, 5, 5, YELLOW), "same seed, same block");
    }

    @Test
    void almostEveryFaceIsMixed() {
        FacePaint p = new FacePaint(0.03, FacePaint.defaultWeights());
        int faces = 0;
        int mixed = 0;
        for (long cell = 0; cell < 2000; cell++) {
            long seed = FacePaint.cellSeed(99, cell);
            int concrete = 0;
            for (int u = 1; u <= 14; u++) {
                for (int v = 1; v <= 14; v++) if (p.state(seed, 0, v, u, YELLOW).equals(YELLOW.b())) concrete++;
            }
            faces++;
            // at least 8 % of each colour on the 196 blocks
            if (concrete >= 16 && concrete <= 180) mixed++;
        }
        assertTrue(mixed >= faces * 0.9, mixed + " / " + faces + " faces mixed");
    }
}
