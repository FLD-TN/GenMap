package com.dex.genmap.model;

/**
 * The 16x16x16 cube grid of the base world (same offset as GenCore {@code world.grid-offset}) and cell keys.
 * A cell = one cube: x / y / z are cube coordinates, a block belongs to cell {@code floor((b - offset) / 16)}.
 */
public record Grid(int ox, int oy, int oz) {

    public Grid {
        ox = Math.floorMod(ox, 16);
        oy = Math.floorMod(oy, 16);
        oz = Math.floorMod(oz, 16);
    }

    public int cellX(int bx) {
        return Math.floorDiv(bx - ox, 16);
    }

    public int cellY(int by) {
        return Math.floorDiv(by - oy, 16);
    }

    public int cellZ(int bz) {
        return Math.floorDiv(bz - oz, 16);
    }

    public int minX(int cx) {
        return cx * 16 + ox;
    }

    public int minY(int cy) {
        return cy * 16 + oy;
    }

    public int minZ(int cz) {
        return cz * 16 + oz;
    }

    private static final int BIAS = 1 << 20;
    private static final long MASK = (1L << 21) - 1;

    /** One long per cell (coordinates within +-1 million cubes). */
    public static long key(int x, int y, int z) {
        return ((long) (x + BIAS) & MASK) << 42 | ((long) (y + BIAS) & MASK) << 21 | ((long) (z + BIAS) & MASK);
    }

    public static int keyX(long k) {
        return (int) ((k >>> 42) & MASK) - BIAS;
    }

    public static int keyY(long k) {
        return (int) ((k >>> 21) & MASK) - BIAS;
    }

    public static int keyZ(long k) {
        return (int) (k & MASK) - BIAS;
    }

    /** Column key (x, z of a cell). */
    public static long column(int x, int z) {
        return key(x, 0, z);
    }
}
