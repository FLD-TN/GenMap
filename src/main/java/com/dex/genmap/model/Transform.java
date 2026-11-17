package com.dex.genmap.model;

/**
 * How a piece is placed: mirrored on x first ({@code Mirror.FRONT_BACK}), then turned clockwise {@code rot} times
 * seen from above ({@code StructureRotation.CLOCKWISE_90}: north becomes east).
 */
public record Transform(int rot, boolean mirror) {

    public static final Transform NONE = new Transform(0, false);

    public Transform {
        rot = Math.floorMod(rot, 4);
    }

    /** Index in the source piece of the block that ends up at local x, y, z. */
    public int source(int x, int y, int z) {
        for (int r = 0; r < rot; r++) {
            // undo one clockwise turn: (x, z) <- (15 - z, x)
            int nx = z;
            int nz = 15 - x;
            x = nx;
            z = nz;
        }
        if (mirror) x = 15 - x;
        return Piece.index(x, y, z);
    }

    /** Where offset dx, dz of a footprint {@code w} x {@code d} (cells) goes: {x, z, new w, new d}. */
    public int[] footprint(int dx, int dz, int w, int d) {
        if (mirror) dx = w - 1 - dx;
        for (int r = 0; r < rot; r++) {
            int nx = d - 1 - dz;
            int nz = dx;
            dx = nx;
            dz = nz;
            int t = w;
            w = d;
            d = t;
        }
        return new int[]{dx, dz, w, d};
    }
}
