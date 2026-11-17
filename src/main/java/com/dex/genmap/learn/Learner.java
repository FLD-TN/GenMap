package com.dex.genmap.learn;

import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Piece;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Reads the template map cell by cell (one cell = one cube of the grid):
 * <ul>
 *     <li>ground layer: kept (skeleton); its sunken cubes become pit groups that move every week;</li>
 *     <li>cells touching a no-build area (KOTH, road corridors): kept (skeleton);</li>
 *     <li>columns touching the spawn or an "untouched" area: never written;</li>
 *     <li>every other cell with at least {@code minBlocks} blocks is a piece (closed pieces get a door), and how
 *     often each layer has a cube (alone / above another cube) is counted.</li>
 * </ul>
 */
public final class Learner {

    private static final String BEDROCK = "minecraft:bedrock";

    /**
     * @param groundY     y of the ground surface (map Main: 83); its cube layer is the ground layer
     * @param untouched   spawn + areas never written
     * @param areas       no-build areas kept as they are (KOTH, roads)
     * @param unbreakable block states nobody can break (bedrock, barrier...): a piece with one is not used
     */
    public record Spec(Grid grid, int minX, int minZ, int maxX, int maxZ, int maxY, int groundY,
                       List<Box> untouched, List<Box> areas, int minBlocks, Predicate<String> unbreakable) {
    }

    /** What was found, for the admin. */
    public record Report(int cells, int pieces, int closedFixed, int skipped, int pitGroups, int pitCells) {
    }

    private Report report;

    public Report report() {
        return report;
    }

    public Library learn(Spec spec, BlockSource source) throws IOException {
        Grid g = spec.grid();
        int cx0 = g.cellX(spec.minX());
        int cx1 = g.cellX(spec.maxX());
        int cz0 = g.cellZ(spec.minZ());
        int cz1 = g.cellZ(spec.maxZ());
        int ground = g.cellY(spec.groundY());
        int top = g.cellY(spec.maxY());
        Map<Long, Piece.Builder> builders = new HashMap<>();
        source.forEach(g.minX(cx0), g.minZ(cz0), g.minX(cx1) + 15, g.minZ(cz1) + 15, g.minY(ground), g.minY(top) + 15,
                (x, y, z, state) -> {
                    int cx = g.cellX(x);
                    int cy = g.cellY(y);
                    int cz = g.cellZ(z);
                    builders.computeIfAbsent(Grid.key(cx, cy, cz), k -> new Piece.Builder())
                            .set(x - g.minX(cx), y - g.minY(cy), z - g.minZ(cz), state);
                });

        Set<Long> untouched = new HashSet<>();
        Set<Long> pitColumns = new HashSet<>();
        Set<Long> areaCells = new HashSet<>();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                long col = Grid.column(cx, cz);
                boolean skip = false;
                for (Box b : spec.untouched()) if (b.touchesColumn(g, cx, cz)) skip = true;
                if (skip) {
                    untouched.add(col);
                    continue;
                }
                boolean area = false;
                for (Box b : spec.areas()) {
                    if (!b.touchesColumn(g, cx, cz)) continue;
                    area = true;
                    for (int cy = ground; cy <= top; cy++) if (b.touchesCell(g, cx, cy, cz)) areaCells.add(Grid.key(cx, cy, cz));
                }
                if (!area) pitColumns.add(col);
            }
        }

        Map<Long, Piece> skeleton = new LinkedHashMap<>();
        Set<Long> originalPits = new HashSet<>();
        List<Long> plain = new ArrayList<>();
        int surface = spec.groundY() - g.minY(ground);
        Piece empty = new Piece.Builder().build();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (untouched.contains(Grid.column(cx, cz))) continue;
                long k = Grid.key(cx, ground, cz);
                Piece.Builder b = builders.get(k);
                Piece p = b == null ? empty : b.build();
                skeleton.put(k, p);
                int bedrock = p.count(BEDROCK::equals);
                if (!pitColumns.contains(Grid.column(cx, cz))) continue;
                if (bedrock < 2048) {
                    originalPits.add(k);
                } else if (fullSurface(p, surface)) {
                    plain.add(k);
                }
            }
        }

        // random cells: pieces + how often a layer has a cube
        int layers = top - ground + 1;
        int[] total = new int[layers];
        int[] has = new int[layers];
        int[] totalAbove = new int[layers];
        int[] hasAbove = new int[layers];
        int[] totalAboveEmpty = new int[layers];
        int[] hasAboveEmpty = new int[layers];
        List<Piece> pieces = new ArrayList<>();
        int closedFixed = 0;
        int skipped = 0;
        int cells = 0;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (untouched.contains(Grid.column(cx, cz))) continue;
                boolean below = false;
                for (int cy = ground + 1; cy <= top; cy++) {
                    long k = Grid.key(cx, cy, cz);
                    Piece.Builder b = builders.get(k);
                    Piece p = b == null ? null : b.build();
                    boolean cube = p != null && p.solidCount() >= spec.minBlocks();
                    if (areaCells.contains(k)) {
                        skeleton.put(k, p == null ? empty : p);
                        below = cube;
                        continue;
                    }
                    cells++;
                    if (cube && p.any(spec.unbreakable())) {
                        skipped++;
                        cube = false;
                    }
                    int i = cy - ground;
                    total[i]++;
                    if (cube) has[i]++;
                    if (cy > ground + 1) {
                        if (below) {
                            totalAbove[i]++;
                            if (cube) hasAbove[i]++;
                        } else {
                            totalAboveEmpty[i]++;
                            if (cube) hasAboveEmpty[i]++;
                        }
                    }
                    if (cube) {
                        Piece open = openUp(p, k);
                        if (open != p) closedFixed++;
                        pieces.add(open);
                    }
                    below = cube;
                }
            }
        }
        double[] occ = ratio(has, total);
        double[] occAbove = ratio(hasAbove, totalAbove);
        double[] occAboveEmpty = ratio(hasAboveEmpty, totalAboveEmpty);
        List<Library.PitGroup> pits = groups(originalPits, skeleton);
        report = new Report(cells, pieces.size(), closedFixed, skipped, pits.size(), originalPits.size());
        return new Library(g, cx0, cz0, cx1, cz1, ground, top, List.copyOf(pieces), occ, occAbove, occAboveEmpty,
                skeleton, untouched, pitColumns, pits, originalPits, List.copyOf(plain));
    }

    private static double[] ratio(int[] a, int[] b) {
        double[] r = new double[a.length];
        for (int i = 0; i < a.length; i++) r[i] = b[i] == 0 ? 0 : (double) a[i] / b[i];
        return r;
    }

    /** Ground surface (local y) has no hole: good to fill an old pit with. */
    private static boolean fullSurface(Piece p, int y) {
        if (y < 0 || y > 15) return false;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) if (Piece.isAir(p.state(x, y, z))) return false;
        }
        return true;
    }

    /** Sunken cells next to each other (x / z) form one group. */
    static List<Library.PitGroup> groups(Set<Long> pits, Map<Long, Piece> cells) {
        List<Library.PitGroup> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long start : pits) {
            if (!seen.add(start)) continue;
            List<Long> comp = new ArrayList<>();
            ArrayDeque<Long> q = new ArrayDeque<>(List.of(start));
            while (!q.isEmpty()) {
                long k = q.poll();
                comp.add(k);
                int x = Grid.keyX(k);
                int y = Grid.keyY(k);
                int z = Grid.keyZ(k);
                for (long n : new long[]{Grid.key(x + 1, y, z), Grid.key(x - 1, y, z), Grid.key(x, y, z + 1),
                        Grid.key(x, y, z - 1)}) {
                    if (pits.contains(n) && seen.add(n)) q.add(n);
                }
            }
            int minX = Integer.MAX_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int maxZ = Integer.MIN_VALUE;
            for (long k : comp) {
                minX = Math.min(minX, Grid.keyX(k));
                maxX = Math.max(maxX, Grid.keyX(k));
                minZ = Math.min(minZ, Grid.keyZ(k));
                maxZ = Math.max(maxZ, Grid.keyZ(k));
            }
            List<int[]> offsets = new ArrayList<>();
            List<Piece> pieces = new ArrayList<>();
            comp.sort(Long::compare);
            for (long k : comp) {
                offsets.add(new int[]{Grid.keyX(k) - minX, Grid.keyZ(k) - minZ});
                pieces.add(cells.get(k));
            }
            out.add(new Library.PitGroup(maxX - minX + 1, maxZ - minZ + 1, offsets, pieces));
        }
        return out;
    }

    /**
     * Pika: a cube always has a way in. A piece with air inside that cannot be reached from outside gets a door
     * 3 wide, 4 high, on one side (cut up to 3 blocks deep). Solid pieces (no air inside) stay as they are.
     */
    static Piece openUp(Piece p, long seed) {
        if (!closed(p)) return p;
        Piece.Builder b = p.toBuilder();
        int side = (int) Math.floorMod(seed ^ (seed >>> 21), 4L);
        for (int depth = 0; depth < 3; depth++) {
            for (int u = 6; u <= 8; u++) {
                for (int y = 1; y <= 4; y++) {
                    switch (side) {
                        case 0 -> b.set(depth, y, u, Piece.AIR);
                        case 1 -> b.set(15 - depth, y, u, Piece.AIR);
                        case 2 -> b.set(u, y, depth, Piece.AIR);
                        default -> b.set(u, y, 15 - depth, Piece.AIR);
                    }
                }
            }
            Piece q = b.build();
            if (!closed(q)) return q;
        }
        return b.build();
    }

    private static boolean passable(String s) {
        return Piece.isAir(s) || Piece.isLight(s);
    }

    /** Air inside exists but none of it is reachable from the outside faces. */
    static boolean closed(Piece p) {
        boolean[] open = new boolean[4096];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        int inside = 0;
        for (int i = 0; i < 4096; i++) {
            int x = i & 15;
            int z = (i >> 4) & 15;
            int y = i >> 8;
            boolean edge = x == 0 || x == 15 || y == 0 || y == 15 || z == 0 || z == 15;
            if (!passable(p.state(i))) continue;
            if (edge) {
                open[i] = true;
                q.add(i);
            } else {
                inside++;
            }
        }
        if (inside == 0) return false;
        int reached = 0;
        while (!q.isEmpty()) {
            int i = q.poll();
            int x = i & 15;
            int z = (i >> 4) & 15;
            int y = i >> 8;
            int[][] n = {{x + 1, y, z}, {x - 1, y, z}, {x, y + 1, z}, {x, y - 1, z}, {x, y, z + 1}, {x, y, z - 1}};
            for (int[] c : n) {
                if (c[0] < 0 || c[0] > 15 || c[1] < 0 || c[1] > 15 || c[2] < 0 || c[2] > 15) continue;
                int j = Piece.index(c[0], c[1], c[2]);
                if (open[j] || !passable(p.state(j))) continue;
                open[j] = true;
                reached++;
                q.add(j);
            }
        }
        return reached == 0;
    }
}
