package com.dex.genmap.gen;

/**
 * Colours of the cube shells, like the template: the 12 edges of a cube in the frame block (palette C, cyan
 * terracotta), the 14 x 14 inside of every face a natural mix of the palette's terracotta (A) and concrete (B).
 * <p>
 * The mix: a smooth random density over the face (value noise), turned into blocks by a 2 x 2 dither, so the face
 * flows from plain terracotta through loose dots and checker to concrete, in blotches of its own on every face.
 * Only blocks of the 3 palette roles are painted; glass, stairs, lights and the like stay. Everything is a hash of
 * the plan seed and the position, so the same seed paints the same map.
 */
public final class FacePaint {

    /** 2 x 2 dither: density 0.5 gives an exact checker. */
    private static final double[][] DITHER = {{0.125, 0.625}, {0.875, 0.375}};

    private final double plainChance;
    private final double scale;
    private final double contrast;

    /**
     * @param plainChance faces in one colour only (0..1)
     * @param scale       size of the blotches in blocks (bigger = wider areas of one look)
     * @param contrast    1 = soft mix, more = sharper areas of plain colour next to checker
     */
    public FacePaint(double plainChance, double scale, double contrast) {
        this.plainChance = Math.max(0, Math.min(1, plainChance));
        this.scale = Math.max(1, scale);
        this.contrast = Math.max(0.1, contrast);
    }

    /**
     * The block for a palette-role block at local x, y, z (0..15) of a painted cell: the frame on an edge, A or B
     * on a face, {@code null} inside the cube (normal palette remap).
     */
    public String state(long cellSeed, int x, int y, int z, Palette pal) {
        boolean bx = x == 0 || x == 15;
        boolean by = y == 0 || y == 15;
        boolean bz = z == 0 || z == 15;
        int planes = (bx ? 1 : 0) + (by ? 1 : 0) + (bz ? 1 : 0);
        if (planes == 0) return null;
        if (planes >= 2) return pal.c();
        int face;
        int u;
        int v;
        if (bx) {
            face = x == 0 ? 0 : 1;
            u = z;
            v = y;
        } else if (by) {
            face = y == 0 ? 2 : 3;
            u = x;
            v = z;
        } else {
            face = z == 0 ? 4 : 5;
            u = x;
            v = y;
        }
        return concrete(mix(cellSeed, face + 1), u, v) ? pal.b() : pal.a();
    }

    /** One face at u, v (1..14 inside the frame): true = concrete (B). */
    boolean concrete(long faceSeed, int u, int v) {
        boolean swap = (faceSeed & 1) == 0;
        if (unit(faceSeed, -1, -1) < plainChance) return swap;
        // two octaves of value noise: wide blotches + a little finer detail
        double n = 0.7 * noise(faceSeed, u / scale, v / scale) + 0.3 * noise(mix(faceSeed, 3), u * 2 / scale, v * 2 / scale);
        double d = Math.max(0, Math.min(1, 0.5 + (n - 0.5) * contrast));
        // half dither, half random: checker where the density is even, loose natural dots elsewhere
        double t = 0.5 * DITHER[u & 1][v & 1] + 0.5 * unit(faceSeed, u + 50, v + 50);
        return (t < d) != swap;
    }

    /** Smooth value noise in [0, 1]: random values on a unit lattice, smoothstep between them. */
    private static double noise(long s, double x, double y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        double fx = smooth(x - x0);
        double fy = smooth(y - y0);
        double a = unit(s, x0, y0);
        double b = unit(s, x0 + 1, y0);
        double c = unit(s, x0, y0 + 1);
        double e = unit(s, x0 + 1, y0 + 1);
        return lerp(lerp(a, b, fx), lerp(c, e, fx), fy);
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Seed of one cell of the plan. */
    public static long cellSeed(long planSeed, long cellKey) {
        return mix(planSeed, cellKey);
    }

    static long mix(long a, long b) {
        long z = a * 0x9E3779B97F4A7C15L + b + 0x632BE59BD9B4E019L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Hash of seed and u, v in [0, 1). */
    static double unit(long s, int u, int v) {
        return (mix(s, ((long) u << 20) ^ (v & 0xFFFFFL)) >>> 11) * 0x1.0p-53;
    }
}
