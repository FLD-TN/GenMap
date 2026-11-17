package com.dex.genmap.gen;

import com.dex.genmap.model.Piece;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Random cube shells (not from the template): 1..5 faces (never 6, so there is always a way in), the floor most of
 * the time, doors and windows in the walls, edges in the trim block, a few blocks of the accent block, invisible
 * lights inside. Built from the 3 roles of the palette (A wall, B trim, C accent), so the week's palette colours it.
 */
public final class Procedural {

    /** {@code faces[n]} = weight of a shell with n faces (n = 1..5, index 0 unused). */
    public record Spec(int[] faces, double floorChance, double doorChance, double windowChance, double accentChance,
                       int lightsMin, int lightsMax, String wall, String trim, String accent) {
    }

    // face ids
    static final int DOWN = 0;
    static final int UP = 1;
    static final int NORTH = 2;
    static final int SOUTH = 3;
    static final int WEST = 4;
    static final int EAST = 5;

    private Procedural() {
    }

    public static Piece make(Random r, Spec s) {
        boolean[] face = faces(r, s);
        Piece.Builder b = new Piece.Builder();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int on = 0;
                    if (y == 0 && face[DOWN]) on++;
                    if (y == 15 && face[UP]) on++;
                    if (z == 0 && face[NORTH]) on++;
                    if (z == 15 && face[SOUTH]) on++;
                    if (x == 0 && face[WEST]) on++;
                    if (x == 15 && face[EAST]) on++;
                    if (on == 0) continue;
                    // a block on 2+ boundary planes of the cube lies on an edge
                    int planes = (y == 0 || y == 15 ? 1 : 0) + (z == 0 || z == 15 ? 1 : 0) + (x == 0 || x == 15 ? 1 : 0);
                    String st = planes >= 2 ? s.trim() : (r.nextDouble() < s.accentChance() ? s.accent() : s.wall());
                    b.set(x, y, z, st);
                }
            }
        }
        int floor = face[DOWN] ? 1 : 0;
        for (int f : new int[]{NORTH, SOUTH, WEST, EAST}) {
            if (!face[f]) continue;
            if (r.nextDouble() < s.doorChance()) {
                int u = 2 + r.nextInt(10);
                cut(b, f, u, u + 2, floor, floor + 3);
            }
            if (r.nextDouble() < s.windowChance()) {
                int w = 2 + r.nextInt(3);
                int u = 2 + r.nextInt(12 - w);
                int y = 6 + r.nextInt(4);
                cut(b, f, u, u + w - 1, y, y + 1);
            }
        }
        int lights = s.lightsMin() + (s.lightsMax() > s.lightsMin() ? r.nextInt(s.lightsMax() - s.lightsMin() + 1) : 0);
        for (int i = 0; i < lights; i++) {
            int x = 2 + r.nextInt(12);
            int y = 3 + r.nextInt(10);
            int z = 2 + r.nextInt(12);
            if (Piece.isAir(b.get(x, y, z))) b.set(x, y, z, "minecraft:light[level=15,waterlogged=false]");
        }
        return b.build();
    }

    /** Which faces the shell has: n faces (weighted), the floor first when it is rolled. */
    static boolean[] faces(Random r, Spec s) {
        int total = 0;
        for (int n = 1; n <= 5; n++) total += Math.max(0, s.faces()[n]);
        int n = 5;
        if (total > 0) {
            int roll = r.nextInt(total);
            for (int i = 1; i <= 5; i++) {
                roll -= Math.max(0, s.faces()[i]);
                if (roll < 0) {
                    n = i;
                    break;
                }
            }
        }
        boolean[] face = new boolean[6];
        List<Integer> rest = new ArrayList<>(List.of(UP, NORTH, SOUTH, WEST, EAST));
        int left = n;
        if (r.nextDouble() < s.floorChance()) {
            face[DOWN] = true;
            left--;
        } else {
            rest.add(DOWN);
        }
        for (int i = 0; i < left && !rest.isEmpty(); i++) face[rest.remove(r.nextInt(rest.size()))] = true;
        return face;
    }

    /** Cuts an opening in a wall face: u = position along the wall, y from y0 to y1 (inclusive). */
    private static void cut(Piece.Builder b, int face, int u0, int u1, int y0, int y1) {
        for (int u = Math.max(1, u0); u <= Math.min(14, u1); u++) {
            for (int y = Math.max(1, y0); y <= Math.min(14, y1); y++) {
                switch (face) {
                    case NORTH -> b.set(u, y, 0, Piece.AIR);
                    case SOUTH -> b.set(u, y, 15, Piece.AIR);
                    case WEST -> b.set(0, y, u, Piece.AIR);
                    default -> b.set(15, y, u, Piece.AIR);
                }
            }
        }
    }
}
