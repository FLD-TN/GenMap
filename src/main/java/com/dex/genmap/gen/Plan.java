package com.dex.genmap.gen;

import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Piece;
import com.dex.genmap.model.Transform;

import java.util.Map;

/**
 * The map of one week: what every cell of the play area gets. Cells missing from {@code cells} are never written
 * (spawn and untouched areas). {@link #EMPTY} = air.
 */
public final class Plan {

    /**
     * {@code exact}: written with the template colours (spawn in a preview), not the week's palette.
     * {@code paint}: a cube of the week (template piece or random shell): frame and faces painted ({@link FacePaint}).
     * {@code shell}: a random shell (always painted); a template piece keeps its faces when they are learned.
     */
    public record Placement(Piece piece, Transform transform, boolean exact, boolean paint, boolean shell) {
        public Placement(Piece piece, Transform transform) {
            this(piece, transform, false, false, false);
        }

        public Placement(Piece piece, Transform transform, boolean exact) {
            this(piece, transform, exact, false, false);
        }

        public static Placement cube(Piece piece, Transform transform) {
            return new Placement(piece, transform, false, true, false);
        }

        public static Placement shell(Piece piece) {
            return new Placement(piece, Transform.NONE, false, true, true);
        }
    }

    public static final Placement EMPTY = new Placement(null, Transform.NONE);

    private final long seed;
    private final Library library;
    private final Map<Long, Placement> cells;
    private final int pitsPlaced;

    public Plan(long seed, Library library, Map<Long, Placement> cells, int pitsPlaced) {
        this.seed = seed;
        this.library = library;
        this.cells = cells;
        this.pitsPlaced = pitsPlaced;
    }

    public long seed() {
        return seed;
    }

    public Library library() {
        return library;
    }

    public Map<Long, Placement> cells() {
        return cells;
    }

    public int pitsPlaced() {
        return pitsPlaced;
    }

    /** Lowest / highest block y the plan writes. */
    public int minY() {
        return library.grid().minY(library.ground());
    }

    public int maxY() {
        return library.grid().minY(library.top()) + 15;
    }

    /**
     * Block state (before the palette, before turning) at world x, y, z, with the transform of its cell:
     * {@code null} = not written.
     */
    public Placement placement(int x, int y, int z) {
        Grid g = library.grid();
        return cells.get(Grid.key(g.cellX(x), g.cellY(y), g.cellZ(z)));
    }

    /** State of the source piece for world x, y, z inside the placement's cell (air for {@link #EMPTY}). */
    public String sourceState(Placement p, int x, int y, int z) {
        if (p.piece() == null) return Piece.AIR;
        Grid g = library.grid();
        int lx = x - g.minX(g.cellX(x));
        int ly = y - g.minY(g.cellY(y));
        int lz = z - g.minZ(g.cellZ(z));
        return p.piece().state(p.transform().source(lx, ly, lz));
    }
}
