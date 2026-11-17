package com.dex.genmap.gen;

import com.dex.genmap.model.Piece;

import java.util.ArrayList;
import java.util.List;

/**
 * The faces of the template's cubes: for every whole face (14 x 14 inside the frame, all of it in the template's
 * terracotta or concrete, no opening), which blocks are concrete. Random shells take one of them, turned or mirrored,
 * so they are drawn the way the template draws its cubes. Faces are kept as often as the template has them (a look
 * the map uses a lot comes up a lot).
 */
public final class FaceBook {

    private static final int N = 14;

    private final List<long[]> masks;

    private FaceBook(List<long[]> masks) {
        this.masks = masks;
    }

    /** {@code a} / {@code b}: terracotta / concrete of the template (palette roles A and B). */
    public static FaceBook learn(List<Piece> pieces, String a, String b) {
        List<long[]> out = new ArrayList<>();
        for (Piece p : pieces) {
            for (int face = 0; face < 6; face++) {
                long[] m = new long[4];
                boolean whole = true;
                for (int j = 0; j < N && whole; j++) {
                    for (int i = 0; i < N; i++) {
                        String s = p.state(x(face, i + 1, j + 1), y(face, i + 1, j + 1), z(face, i + 1, j + 1));
                        if (s.equals(b)) {
                            int bit = j * N + i;
                            m[bit >> 6] |= 1L << (bit & 63);
                        } else if (!s.equals(a)) {
                            whole = false;
                            break;
                        }
                    }
                }
                if (whole) out.add(m);
            }
        }
        return new FaceBook(List.copyOf(out));
    }

    public int size() {
        return masks.size();
    }

    /**
     * Face {@code index}, turned / mirrored by {@code orient} (0..7), at u, v (1..14 inside the frame): true =
     * concrete.
     */
    public boolean concrete(int index, int orient, int u, int v) {
        int i = u - 1;
        int j = v - 1;
        if ((orient & 1) != 0) {
            int t = i;
            i = j;
            j = t;
        }
        if ((orient & 2) != 0) i = N - 1 - i;
        if ((orient & 4) != 0) j = N - 1 - j;
        int bit = j * N + i;
        return (masks.get(index)[bit >> 6] & (1L << (bit & 63))) != 0;
    }

    // face u, v -> piece x, y, z (same faces as FacePaint: 0/1 x = 0/15, 2/3 y = 0/15, 4/5 z = 0/15)
    static int x(int face, int u, int v) {
        return switch (face) {
            case 0 -> 0;
            case 1 -> 15;
            default -> u;
        };
    }

    static int y(int face, int u, int v) {
        return switch (face) {
            case 0, 1 -> v;
            case 2 -> 0;
            case 3 -> 15;
            default -> v;
        };
    }

    static int z(int face, int u, int v) {
        return switch (face) {
            case 0, 1 -> u;
            case 2, 3 -> v;
            case 4 -> 0;
            default -> 15;
        };
    }
}
