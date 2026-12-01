package com.dex.genmap.apply;

import com.dex.genmap.gen.FacePaint;
import com.dex.genmap.gen.Palette;
import com.dex.genmap.gen.Plan;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.Transform;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Vehicle;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Writes a {@link Plan} into a world, chunk by chunk:
 * <ol>
 *     <li>the chunk is loaded without blocking ({@code getChunkAtAsync}) and held by a plugin ticket;</li>
 *     <li>a snapshot of it is compared with the plan off the main thread: only blocks that differ are listed;</li>
 *     <li>those blocks are set on the main thread within {@code budgetMs} per tick, without physics.</li>
 * </ol>
 * Loose entities (dropped items, xp, arrows, falling blocks, boats / minecarts) in written cells are removed.
 */
public final class Applier {

    public record Result(boolean ok, int chunks, long changed, long millis) {
    }

    private record Changes(int cx, int cz, int[] where, BlockData[] data, int count) {
    }

    private final Plugin plugin;
    private final World world;
    private final Plan plan;
    private final Palette palette;
    private final FacePaint paint;
    private final String roleA;
    private final String roleB;
    private final String roleC;
    private final int budgetMs;
    private final int inFlight;
    private final boolean clearEntities;
    private final Consumer<Double> progress;
    private final Consumer<Result> done;

    private final Map<String, BlockData> cache = new ConcurrentHashMap<>();
    private final ArrayDeque<long[]> toLoad = new ArrayDeque<>();
    private final ConcurrentLinkedQueue<Changes> ready = new ConcurrentLinkedQueue<>();
    private final Set<Long> ticketed = new HashSet<>();
    private int total;
    private int loading;
    private int pending;
    private int finishedChunks;
    private long changed;
    private Changes current;
    private Chunk currentChunk;
    private int pos;
    private long started;
    private BukkitTask task;
    private volatile boolean failed;
    /** Chunks where blocks changed: sent again to the players who see them (owner 01/12/2026: clients kept holes). */
    private final java.util.List<long[]> written = new java.util.ArrayList<>();

    public Applier(Plugin plugin, World world, Plan plan, Palette palette, FacePaint paint, String roleA, String roleB,
                   String roleC, int budgetMs, int inFlight, boolean clearEntities, Consumer<Double> progress,
                   Consumer<Result> done) {
        this.plugin = plugin;
        this.world = world;
        this.plan = plan;
        this.palette = palette;
        this.paint = paint;
        this.roleA = roleA;
        this.roleB = roleB;
        this.roleC = roleC;
        this.budgetMs = Math.max(1, budgetMs);
        this.inFlight = Math.max(1, inFlight);
        this.clearEntities = clearEntities;
        this.progress = progress;
        this.done = done;
    }

    public void start() {
        Library lib = plan.library();
        Grid g = lib.grid();
        int x0 = Math.floorDiv(g.minX(lib.cx0()), 16);
        int x1 = Math.floorDiv(g.minX(lib.cx1()) + 15, 16);
        int z0 = Math.floorDiv(g.minZ(lib.cz0()), 16);
        int z1 = Math.floorDiv(g.minZ(lib.cz1()) + 15, 16);
        for (int cx = x0; cx <= x1; cx++) for (int cz = z0; cz <= z1; cz++) toLoad.add(new long[]{cx, cz});
        total = toLoad.size();
        started = System.currentTimeMillis();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    /** Stops (plugin disable): what is written stays written. */
    public void cancel() {
        if (task != null) task.cancel();
        task = null;
        for (long k : ticketed) world.removePluginChunkTicket(Grid.keyX(k), Grid.keyZ(k), plugin);
        ticketed.clear();
    }

    public double progress() {
        return total == 0 ? 1 : (double) finishedChunks / total;
    }

    /** Estimated seconds left, -1 at the start. */
    public int secondsLeft() {
        double p = progress();
        if (p <= 0.02) return -1;
        long spent = System.currentTimeMillis() - started;
        return (int) Math.ceil(spent * (1 - p) / p / 1000.0);
    }

    private void tick() {
        long deadline = System.nanoTime() + budgetMs * 1_000_000L;
        while (loading + pending < inFlight && !toLoad.isEmpty()) {
            long[] c = toLoad.poll();
            int cx = (int) c[0];
            int cz = (int) c[1];
            loading++;
            world.getChunkAtAsync(cx, cz, true).whenComplete((chunk, err) -> {
                loading--;
                if (err != null || chunk == null) {
                    plugin.getLogger().warning("Chunk " + cx + " " + cz + " could not be loaded: " + err);
                    finishedChunks++;
                    return;
                }
                chunk.addPluginChunkTicket(plugin);
                ticketed.add(Grid.column(cx, cz));
                if (clearEntities) clearLoose(chunk);
                ChunkSnapshot snap = chunk.getChunkSnapshot(false, false, false);
                pending++;
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        ready.add(diff(cx, cz, snap));
                    } catch (RuntimeException ex) {
                        plugin.getLogger().log(Level.SEVERE, "Chunk " + cx + " " + cz + " could not be compared", ex);
                        failed = true;
                        ready.add(new Changes(cx, cz, new int[0], new BlockData[0], 0));
                    }
                });
            });
        }
        while (System.nanoTime() < deadline) {
            if (current == null) {
                current = ready.poll();
                if (current == null) break;
                currentChunk = world.getChunkAt(current.cx(), current.cz());
                pos = 0;
            }
            int end = Math.min(current.count(), pos + 512);
            int minY = plan.minY();
            for (; pos < end; pos++) {
                int w = current.where()[pos];
                currentChunk.getBlock(w & 15, minY + (w >>> 8), (w >>> 4) & 15).setBlockData(current.data()[pos], false);
            }
            if (pos >= current.count()) {
                changed += current.count();
                if (current.count() > 0) {
                    written.add(new long[]{current.cx(), current.cz()});
                    resend(current.cx(), current.cz());
                }
                long k = Grid.column(current.cx(), current.cz());
                if (ticketed.remove(k)) world.removePluginChunkTicket(current.cx(), current.cz(), plugin);
                pending--;
                finishedChunks++;
                current = null;
                currentChunk = null;
            }
        }
        if (progress != null) progress.accept(progress());
        if (toLoad.isEmpty() && loading == 0 && pending == 0 && current == null && ready.isEmpty()) {
            task.cancel();
            task = null;
            // once more when the light is settled: a client that got the blocks one by one may still show holes
            java.util.List<long[]> again = new java.util.ArrayList<>(written);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (long[] c : again) resend((int) c[0], (int) c[1]);
            }, 40L);
            done.accept(new Result(!failed, total, changed, System.currentTimeMillis() - started));
        }
    }

    /** Blocks of the chunk that differ from the plan: local x | z << 4 | (y - minY) << 8, and the wanted data. */
    private Changes diff(int cx, int cz, ChunkSnapshot snap) {
        int minY = Math.max(plan.minY(), world.getMinHeight());
        int maxY = Math.min(plan.maxY(), world.getMaxHeight() - 1);
        int base = plan.minY();
        int[] where = new int[1024];
        BlockData[] data = new BlockData[1024];
        int n = 0;
        for (int lx = 0; lx < 16; lx++) {
            int x = cx * 16 + lx;
            for (int lz = 0; lz < 16; lz++) {
                int z = cz * 16 + lz;
                Plan.Placement p = null;
                int cellTop = Integer.MIN_VALUE;
                for (int y = minY; y <= maxY; y++) {
                    if (y > cellTop) {
                        p = plan.placement(x, y, z);
                        Grid g = plan.library().grid();
                        cellTop = g.minY(g.cellY(y)) + 15;
                    }
                    if (p == null) continue;
                    String src = plan.sourceState(p, x, y, z);
                    String state = p.exact() ? src : painted(p, src, x, y, z);
                    BlockData want = data(state, p.transform());
                    if (snap.getBlockData(lx, y, lz).equals(want)) continue;
                    if (n == where.length) {
                        where = java.util.Arrays.copyOf(where, n * 2);
                        data = java.util.Arrays.copyOf(data, n * 2);
                    }
                    where[n] = lx | (lz << 4) | ((y - base) << 8);
                    data[n] = want;
                    n++;
                }
            }
        }
        return new Changes(cx, cz, where, data, n);
    }

    /** The week's colour of a source block: frame and face pattern on a painted cube, else the palette remap. */
    private String painted(Plan.Placement p, String src, int x, int y, int z) {
        if (paint != null && p.paint() && (p.shell() || !paint.keepsTemplate())
                && (src.equals(roleA) || src.equals(roleB) || src.equals(roleC))) {
            Grid g = plan.library().grid();
            int cx = g.cellX(x);
            int cy = g.cellY(y);
            int cz = g.cellZ(z);
            long seed = FacePaint.cellSeed(plan.seed(), Grid.key(cx, cy, cz));
            String s = paint.state(seed, x - g.minX(cx), y - g.minY(cy), z - g.minZ(cz), palette);
            if (s != null) return s;
        }
        return palette.remap(src, roleA, roleB, roleC);
    }

    private BlockData data(String state, Transform t) {
        String key = t.rot() == 0 && !t.mirror() ? state : state + '|' + t.rot() + (t.mirror() ? "m" : "");
        return cache.computeIfAbsent(key, k -> {
            BlockData d = parse(state);
            if (t.mirror()) d.mirror(Mirror.FRONT_BACK);
            switch (t.rot()) {
                case 1 -> d.rotate(StructureRotation.CLOCKWISE_90);
                case 2 -> d.rotate(StructureRotation.CLOCKWISE_180);
                case 3 -> d.rotate(StructureRotation.COUNTERCLOCKWISE_90);
                default -> {
                }
            }
            return d;
        });
    }

    /** A state the server does not know (other version) falls back to its block, then to air. */
    private BlockData parse(String state) {
        try {
            return Bukkit.createBlockData(state);
        } catch (IllegalArgumentException ex) {
            int br = state.indexOf('[');
            if (br > 0) {
                try {
                    return Bukkit.createBlockData(state.substring(0, br));
                } catch (IllegalArgumentException ignored) {
                    // air below
                }
            }
            return Material.AIR.createBlockData();
        }
    }

    /**
     * The whole chunk sent again to the players who see it (many single block changes left some clients, Lunar /
     * Sodium, with chunks drawn empty until they walked in or joined again).
     */
    @SuppressWarnings("deprecation")
    private void resend(int cx, int cz) {
        if (!world.isChunkLoaded(cx, cz)) return;
        Chunk c = world.getChunkAt(cx, cz);
        if (c.getPlayersSeeingChunk().isEmpty()) return;
        world.refreshChunk(cx, cz);
    }

    private void clearLoose(Chunk chunk) {
        for (Entity e : chunk.getEntities()) {
            if (!(e instanceof Item || e instanceof ExperienceOrb || e instanceof FallingBlock
                    || e instanceof AbstractArrow || e instanceof Vehicle)) continue;
            Location l = e.getLocation();
            if (plan.placement(l.getBlockX(), l.getBlockY(), l.getBlockZ()) == null) continue;
            // a dropped item carrying its floating name (GenCore drop piles): the name goes with it (owner
            // 01/12/2026: names stayed in the air until a restart); a player / mob in a boat is left alone
            boolean onlyDisplays = true;
            for (Entity rider : e.getPassengers()) if (!(rider instanceof org.bukkit.entity.Display)) onlyDisplays = false;
            if (!onlyDisplays) continue;
            for (Entity rider : java.util.List.copyOf(e.getPassengers())) rider.remove();
            e.remove();
        }
    }
}
