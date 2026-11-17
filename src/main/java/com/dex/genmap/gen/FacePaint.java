package com.dex.genmap.gen;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Colours of the cube shells, like the template: the 12 edges of a cube in the frame block (palette C, cyan
 * terracotta), the 14 x 14 inside of every face a mix of the palette's terracotta (A) and concrete (B) in a pattern
 * picked per face (checker, dissolving checker, patches, noise...). Only blocks of the 3 palette roles are painted;
 * glass, stairs, lights and the like stay. Everything is a hash of the plan seed and the position, so the same seed
 * paints the same map.
 */
public final class FacePaint {

    public static final String CHECKER = "checker";
    public static final String CHECKER_2 = "checker-2x2";
    public static final String DISSOLVE = "dissolve";
    public static final String PATCH = "patch";
    public static final String NOISE = "noise";
    public static final String RINGS = "rings";
    public static final String STRIPES = "stripes";

    /** Default weights of the patterns. */
    public static Map<String, Integer> defaultWeights() {
        Map<String, Integer> w = new LinkedHashMap<>();
        w.put(CHECKER, 25);
        w.put(DISSOLVE, 25);
        w.put(PATCH, 20);
        w.put(NOISE, 10);
        w.put(CHECKER_2, 10);
        w.put(RINGS, 5);
        w.put(STRIPES, 5);
        return w;
    }

    private final double plainChance;
    private final String[] kinds;
    private final int[] weights;
    private final int total;

    public FacePaint(double plainChance, Map<String, Integer> weights) {
        this.plainChance = Math.max(0, Math.min(1, plainChance));
        Map<String, Integer> w = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : weights.entrySet()) {
            if (e.getValue() != null && e.getValue() > 0 && defaultWeights().containsKey(e.getKey())) w.put(e.getKey(), e.getValue());
        }
        if (w.isEmpty()) w.put(CHECKER, 1);
        kinds = w.keySet().toArray(new String[0]);
        this.weights = w.values().stream().mapToInt(Integer::intValue).toArray();
        int t = 0;
        for (int v : this.weights) t += v;
        total = t;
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

    /** Pattern of one face at u, v (1..14 inside the frame): true = concrete (B). */
    boolean concrete(long faceSeed, int u, int v) {
        boolean swap = (faceSeed & 1) == 0;
        double roll = unit(faceSeed, 7, 7);
        if (roll < plainChance) return swap;
        String kind = kinds[pick(faceSeed)];
        boolean on = switch (kind) {
            case CHECKER -> ((u + v) & 1) == 0;
            case CHECKER_2 -> (((u >> 1) + (v >> 1)) & 1) == 0;
            case NOISE -> unit(faceSeed, u, v) < 0.5;
            case RINGS -> ((int) Math.max(Math.abs(u - 7.5), Math.abs(v - 7.5)) & 1) == 0;
            case STRIPES -> Math.floorMod(u + v * ((faceSeed & 2) == 0 ? 1 : -1), 4) < 2;
            case DISSOLVE -> dissolve(faceSeed, u, v);
            default -> patch(faceSeed, u, v);
        };
        return on != swap;
    }

    /** Checker that fades out from one side or corner of the face to a few loose dots. */
    private static boolean dissolve(long s, int u, int v) {
        int dir = (int) ((s >>> 8) & 7);
        double t = switch (dir) {
            case 0 -> u / 15.0;
            case 1 -> 1 - u / 15.0;
            case 2 -> v / 15.0;
            case 3 -> 1 - v / 15.0;
            case 4 -> (u + v) / 30.0;
            case 5 -> 1 - (u + v) / 30.0;
            case 6 -> (u + 15 - v) / 30.0;
            default -> (15 - u + v) / 30.0;
        };
        double keep = 0.08 + 1.1 * t;
        return ((u + v) & 1) == 0 && unit(s, u, v) < keep;
    }

    /** One or two round patches of checker on a plain face, with a ragged rim. */
    private static boolean patch(long s, int u, int v) {
        boolean in = false;
        int blobs = 1 + (int) ((s >>> 12) & 1);
        for (int i = 0; i < blobs; i++) {
            double cu = 1 + unit(s, 40 + i, 1) * 13;
            double cv = 1 + unit(s, 41 + i, 2) * 13;
            double r = 4 + unit(s, 42 + i, 3) * 4;
            double d = Math.hypot(u - cu, v - cv) / r + (unit(s, u, v + 20) - 0.5) * 0.45;
            if (d < 1) in = true;
        }
        return in ? ((u + v) & 1) == 0 : unit(s, u + 30, v) < 0.06;
    }

    private int pick(long s) {
        int roll = (int) Math.floorMod(s >>> 20, (long) total);
        for (int i = 0; i < weights.length; i++) {
            roll -= weights[i];
            if (roll < 0) return i;
        }
        return weights.length - 1;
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
        return (mix(s, ((long) u << 20) ^ v) >>> 11) * 0x1.0p-53;
    }
}
