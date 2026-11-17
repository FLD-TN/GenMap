package com.dex.genmap.gen;

import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Piece;
import com.dex.genmap.model.Transform;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Lays out a week's map from a seed (same seed + same library + same settings = same map):
 * <ol>
 *     <li>sunken cube groups are dug at random places (turned / mirrored), with a gap between groups; the ground of
 *     an old pit is filled with plain ground;</li>
 *     <li>each column, from the ground up: a cube or not, by the chance of its layer and whether the cell below has a
 *     cube (towers like the template); a cube is a template piece (turned / mirrored) or a random shell;</li>
 *     <li>skeleton cells (KOTH, road corridors, ground) keep their own blocks; the cell right above a pit stays
 *     empty so the pit is open.</li>
 * </ol>
 */
public final class Planner {

    /**
     * @param randomShare share of cubes that are random shells (0..1)
     * @param density     layer -> chance of a cube, replacing the learned numbers (empty = learned)
     */
    public record Spec(double randomShare, boolean rotate, boolean mirror, boolean pits, int pitGap, int pitTries,
                       Map<Integer, Double> density, Procedural.Spec shells) {
    }

    private Planner() {
    }

    public static Plan plan(Library lib, long seed, Spec spec) {
        return plan(lib, seed, spec, false);
    }

    /** {@code withSpawn}: also the spawn / untouched cells, template colours (preview worlds only). */
    public static Plan plan(Library lib, long seed, Spec spec, boolean withSpawn) {
        Random r = new Random(seed);
        Map<Long, Plan.Placement> cells = new HashMap<>();
        if (withSpawn) {
            // every cell of the untouched columns: the template copy, or air where the template is empty
            // (else blocks of an earlier preview stay above the spawn ring)
            for (long col : lib.untouched()) {
                for (int cy = lib.ground(); cy <= lib.top(); cy++) {
                    long k = Grid.key(Grid.keyX(col), cy, Grid.keyZ(col));
                    Piece p = lib.spawnCells().get(k);
                    cells.put(k, p != null ? new Plan.Placement(p, Transform.NONE, true) : Plan.EMPTY);
                }
            }
        }

        // 1. pits
        Map<Long, Plan.Placement> newPits = spec.pits() ? placePits(lib, r, spec) : Map.of();
        List<Long> plain = lib.plainGround();
        int g = lib.ground();
        for (Map.Entry<Long, Piece> e : lib.skeleton().entrySet()) {
            long k = e.getKey();
            if (Grid.keyY(k) != g) continue;
            long col = Grid.column(Grid.keyX(k), Grid.keyZ(k));
            Plan.Placement pit = newPits.get(col);
            if (pit != null) {
                cells.put(k, pit);
            } else if (spec.pits() && lib.originalPits().contains(k) && !plain.isEmpty()) {
                Piece fill = lib.skeleton().get(plain.get(r.nextInt(plain.size())));
                cells.put(k, new Plan.Placement(fill, transform(r, spec)));
            } else {
                cells.put(k, new Plan.Placement(e.getValue(), Transform.NONE));
            }
        }

        // 2. cubes above the ground
        List<Piece> pieces = lib.pieces();
        for (int cx = lib.cx0(); cx <= lib.cx1(); cx++) {
            for (int cz = lib.cz0(); cz <= lib.cz1(); cz++) {
                long col = Grid.column(cx, cz);
                if (lib.untouched().contains(col)) continue;
                Boolean below = null;
                for (int cy = g + 1; cy <= lib.top(); cy++) {
                    long k = Grid.key(cx, cy, cz);
                    Piece kept = lib.skeleton().get(k);
                    if (kept != null) {
                        cells.put(k, new Plan.Placement(kept, Transform.NONE));
                        below = kept.solidCount() >= 30;
                        continue;
                    }
                    if (cy == g + 1 && newPits.containsKey(col)) {
                        cells.put(k, Plan.EMPTY);
                        below = false;
                        continue;
                    }
                    Double fixed = spec.density().get(cy);
                    double chance = fixed != null ? fixed : lib.chance(cy, below);
                    boolean cube = (pieces.isEmpty() && spec.randomShare() <= 0) ? false : r.nextDouble() < chance;
                    if (!cube) {
                        cells.put(k, Plan.EMPTY);
                        below = false;
                        continue;
                    }
                    boolean shell = pieces.isEmpty() || r.nextDouble() < spec.randomShare();
                    Plan.Placement p = shell
                            ? Plan.Placement.cube(Procedural.make(r, spec.shells()), Transform.NONE)
                            : Plan.Placement.cube(pieces.get(r.nextInt(pieces.size())), transform(r, spec));
                    cells.put(k, p);
                    below = true;
                }
            }
        }
        return new Plan(seed, lib, cells, newPits.size());
    }

    private static Transform transform(Random r, Spec spec) {
        return new Transform(spec.rotate() ? r.nextInt(4) : 0, spec.mirror() && r.nextBoolean());
    }

    /** Every group of the template at a random free place; a group that finds no place is left out. */
    static Map<Long, Plan.Placement> placePits(Library lib, Random r, Spec spec) {
        Map<Long, Plan.Placement> out = new HashMap<>();
        Set<Long> blocked = new HashSet<>();
        List<Long> free = new ArrayList<>(lib.pitColumns());
        Collections.sort(free);
        if (free.isEmpty()) return out;
        List<Library.PitGroup> groups = new ArrayList<>(lib.pits());
        Collections.shuffle(groups, r);
        for (Library.PitGroup grp : groups) {
            for (int t = 0; t < Math.max(1, spec.pitTries()); t++) {
                Transform tr = transform(r, spec);
                long anchor = free.get(r.nextInt(free.size()));
                int ax = Grid.keyX(anchor);
                int az = Grid.keyZ(anchor);
                List<long[]> cells = new ArrayList<>();
                boolean ok = true;
                for (int i = 0; i < grp.cells().size(); i++) {
                    int[] off = grp.cells().get(i);
                    int[] f = tr.footprint(off[0], off[1], grp.w(), grp.d());
                    long col = Grid.column(ax + f[0], az + f[1]);
                    if (!lib.pitColumns().contains(col) || blocked.contains(col)) {
                        ok = false;
                        break;
                    }
                    cells.add(new long[]{col, i});
                }
                if (!ok) continue;
                for (long[] c : cells) {
                    out.put(c[0], new Plan.Placement(grp.pieces().get((int) c[1]), tr));
                    int x = Grid.keyX(c[0]);
                    int z = Grid.keyZ(c[0]);
                    for (int dx = -spec.pitGap(); dx <= spec.pitGap(); dx++) {
                        for (int dz = -spec.pitGap(); dz <= spec.pitGap(); dz++) blocked.add(Grid.column(x + dx, z + dz));
                    }
                }
                break;
            }
        }
        return out;
    }
}
