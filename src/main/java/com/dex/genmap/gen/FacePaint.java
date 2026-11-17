package com.dex.genmap.gen;

/**
 * Colours of the cube shells, like the template: the 12 edges of a cube in the frame block (palette C, cyan
 * terracotta), the 14 x 14 inside of every face in the palette's terracotta (A) and concrete (B).
 * <p>
 * Learned mode ({@link #withBook}): a face is one of the template's own faces ({@link FaceBook}), turned or mirrored;
 * the template's cubes keep their faces. Noise mode: a smooth random density over the face (value noise) in 2 x 2
 * terracotta clusters on a concrete ground, every cube repainted.
 * Only blocks of the 3 palette roles are painted; glass, stairs, lights and the like stay. Everything is a hash of
 * the plan seed and the position, so the same seed paints the same map.
 */
public final class FacePaint {

    /** 2 x 2 dither: density 0.5 gives an exact checker. */
    private static final double[][] DITHER = {{0.125, 0.625}, {0.875, 0.375}};

    private final double plainChance;
    private final double scale;
    private final double contrast;
    private final double full;
    private final double bias;
    private final boolean learned;
    private final FaceBook book;

    /**
     * @param plainChance faces in one colour only (0..1)
     * @param scale       size of the blotches in blocks (bigger = wider areas of one look)
     * @param contrast    1 = soft mix, more = sharper areas of plain colour next to checker
     * @param full        2 x 2 clusters with all 4 blocks (the rest miss 1 block, or keep a diagonal pair)
     * @param bias        mean density of the terracotta clusters (0.5 = as much as concrete, more = terracotta wins)
     */
    public FacePaint(double plainChance, double scale, double contrast, double full, double bias) {
        this(plainChance, scale, contrast, full, bias, false, null);
    }

    /** @param learned faces from the template ({@link #withBook}), the noise mix when the template gave none */
    public FacePaint(double plainChance, double scale, double contrast, double full, double bias, boolean learned,
                     FaceBook book) {
        this.plainChance = Math.max(0, Math.min(1, plainChance));
        this.scale = Math.max(1, scale);
        this.contrast = Math.max(0.1, contrast);
        this.full = Math.max(0, Math.min(1, full));
        this.bias = Math.max(0, Math.min(1, bias));
        this.learned = learned;
        this.book = book;
    }

    public boolean learned() {
        return learned;
    }

    /** The same settings with the faces of a learned template. */
    public FacePaint withBook(FaceBook book) {
        return new FacePaint(plainChance, scale, contrast, full, bias, learned, book);
    }

    /** Faces taken from the template: its own cubes are left as they are, only random shells are painted. */
    public boolean keepsTemplate() {
        return learned && book != null && book.size() > 0;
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
        long fs = mix(cellSeed, face + 1);
        if (keepsTemplate()) {
            int i = (int) Math.floorMod(fs >>> 8, (long) book.size());
            return book.concrete(i, (int) ((fs >>> 3) & 7), u, v) ? pal.b() : pal.a();
        }
        return concrete(fs, u, v) ? pal.b() : pal.a();
    }

    /**
     * One face at u, v (1..14 inside the frame): true = concrete (B). The face is 7 x 7 clusters of 2 x 2 blocks of
     * terracotta on a concrete ground; a cluster is there or not by the density of its spot ({@code bias} on
     * average, so terracotta is most of the face), and a cluster may miss a block or keep only a diagonal pair, like
     * the template. A plain face is terracotta.
     */
    boolean concrete(long faceSeed, int u, int v) {
        if (unit(faceSeed, -1, -1) < plainChance) return false;
        int cu = Math.max(0, Math.min(6, (u - 1) >> 1));
        int cv = Math.max(0, Math.min(6, (v - 1) >> 1));
        int iu = (u - 1) & 1;
        int iv = (v - 1) & 1;
        double px = cu * 2 + 1.5;
        double py = cv * 2 + 1.5;
        // two octaves of value noise: wide blotches + a little finer detail
        double n = 0.7 * noise(faceSeed, px / scale, py / scale) + 0.3 * noise(mix(faceSeed, 3), px * 2 / scale, py * 2 / scale);
        double d = Math.max(0, Math.min(1, bias + (n - 0.5) * contrast));
        // half dither, half random: clusters in checker where the density is even, loose elsewhere
        double t = 0.5 * DITHER[cu & 1][cv & 1] + 0.5 * unit(faceSeed, cu + 50, cv + 50);
        boolean on = t < d && clusterBlock(unit(faceSeed, cu + 90, cv + 90), unit(faceSeed, cu + 130, cv + 130), iu, iv);
        return !on;
    }

    /** Which of the 4 blocks a terracotta cluster keeps: all, all but one corner, or one diagonal pair. */
    private boolean clusterBlock(double shape, double pick, int iu, int iv) {
        if (shape < full) return true;
        int corner = iu + iv * 2;
        if (shape < full + (1 - full) * 0.6) return corner != (int) (pick * 4);
        boolean main = iu == iv;
        return pick < 0.5 ? main : !main;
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
