package com.dex.genmap.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The blocks of one 16x16x16 cube: a palette of block states (index 0 is always air) and one palette index per
 * block, at {@code (y << 8) | (z << 4) | x}.
 */
public final class Piece {

    public static final String AIR = "minecraft:air";
    public static final String LIGHT = "minecraft:light";

    private final String[] palette;
    private final short[] blocks;

    public Piece(String[] palette, short[] blocks) {
        if (blocks.length != 4096) throw new IllegalArgumentException("4096 blocks");
        this.palette = palette;
        this.blocks = blocks;
    }

    public static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    public String[] palette() {
        return palette;
    }

    public short[] blocks() {
        return blocks;
    }

    public String state(int i) {
        return palette[blocks[i]];
    }

    public String state(int x, int y, int z) {
        return palette[blocks[index(x, y, z)]];
    }

    public static boolean isAir(String s) {
        return s.equals(AIR) || s.equals("minecraft:cave_air") || s.equals("minecraft:void_air");
    }

    /** Light blocks (invisible light sources) do not count as walls. */
    public static boolean isLight(String s) {
        return s.equals(LIGHT) || s.startsWith(LIGHT + "[");
    }

    /** Blocks that are neither air nor light. */
    public int solidCount() {
        int n = 0;
        boolean[] real = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) real[i] = !isAir(palette[i]) && !isLight(palette[i]);
        for (short b : blocks) if (real[b]) n++;
        return n;
    }

    public int count(Predicate<String> test) {
        int n = 0;
        boolean[] hit = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) hit[i] = test.test(palette[i]);
        for (short b : blocks) if (hit[b]) n++;
        return n;
    }

    public boolean any(Predicate<String> test) {
        for (int i = 0; i < palette.length; i++) {
            if (!test.test(palette[i])) continue;
            for (short b : blocks) if (b == i) return true;
        }
        return false;
    }

    /** Builds a piece block by block; unset blocks are air. */
    public static final class Builder {
        private final List<String> palette = new ArrayList<>(List.of(AIR));
        private final Map<String, Short> ids = new HashMap<>(Map.of(AIR, (short) 0));
        private final short[] blocks = new short[4096];

        public Builder set(int x, int y, int z, String state) {
            return set(index(x, y, z), state);
        }

        public Builder set(int i, String state) {
            if (isAir(state)) state = AIR;
            Short id = ids.get(state);
            if (id == null) {
                id = (short) palette.size();
                palette.add(state);
                ids.put(state, id);
            }
            blocks[i] = id;
            return this;
        }

        public String get(int x, int y, int z) {
            return palette.get(blocks[index(x, y, z)]);
        }

        public Piece build() {
            return new Piece(palette.toArray(new String[0]), blocks.clone());
        }
    }

    /** A copy to change. */
    public Builder toBuilder() {
        Builder b = new Builder();
        for (int i = 0; i < 4096; i++) if (blocks[i] != 0) b.set(i, palette[blocks[i]]);
        return b;
    }
}
