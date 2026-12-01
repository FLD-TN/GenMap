package com.dex.genmap;

import com.dex.gencore.GenCorePlugin;
import com.dex.gencore.api.GenMenuApi;
import com.dex.gencore.api.MapRegenerator;
import com.dex.gencore.config.MapArea;
import com.dex.gencore.util.BlockPos;
import com.dex.gencore.util.Text;
import com.dex.genmap.apply.Applier;
import com.dex.genmap.config.History;
import com.dex.genmap.config.MapSettings;
import com.dex.genmap.config.Palettes;
import com.dex.genmap.gen.FaceBook;
import com.dex.genmap.gen.FacePaint;
import com.dex.genmap.gen.Palette;
import com.dex.genmap.gen.Plan;
import com.dex.genmap.gen.Planner;
import com.dex.genmap.gen.Procedural;
import com.dex.genmap.learn.BlockSource;
import com.dex.genmap.learn.Box;
import com.dex.genmap.learn.Learner;
import com.dex.genmap.model.Grid;
import com.dex.genmap.model.Library;
import com.dex.genmap.model.LibraryIO;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * GenMap: the base map of every week, made in place like Pika's ("randomly generated from modular sections").
 * Registers itself as GenCore's {@link MapRegenerator}: the weekly reset then needs no template world and no restart.
 */
public final class GenMapPlugin extends JavaPlugin implements Listener, MapRegenerator {

    private MapSettings settings;
    private Palettes palettes;
    private YamlConfiguration messages;
    private History history;
    private volatile Library library;
    private volatile boolean busy;
    private Applier running;
    private boolean runningBase;
    private BossBar bar;
    private final Map<UUID, Long> lockedTold = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String f : List.of("palettes.yml", "messages.yml")) {
            if (!new File(getDataFolder(), f).exists()) saveResource(f, false);
        }
        reloadFiles();
        // the folder the owner copies the template world into
        File template = new File(getDataFolder(), settings.template());
        if (!template.exists() && !template.mkdirs()) getLogger().warning("Cannot create " + template);
        history = new History(new File(getDataFolder(), "data/history.yml"));
        File lib = libraryFile();
        if (lib.isFile()) {
            // loaded now (a few hundred KB): a weekly reset caught up right after start-up needs it
            try {
                Library l = LibraryIO.load(lib);
                library = l;
                getLogger().info("Library: " + l.pieces().size() + " pieces, " + l.pits().size() + " pit group(s)");
            } catch (IOException | RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Cannot read " + lib + " (run /genmap learn)", ex);
            }
        } else {
            getLogger().warning("No library yet: copy the template map to plugins/GenMap/" + settings.template()
                    + "/ and run /genmap learn");
        }
        GenMenuApi.setMapRegenerator(this);
        getServer().getPluginManager().registerEvents(this, this);
        Commands cmds = new Commands(this);
        PluginCommand pc = getCommand("genmap");
        if (pc != null) {
            pc.setExecutor(cmds);
            pc.setTabCompleter(cmds);
        }
    }

    @Override
    public void onDisable() {
        GenMenuApi.setMapRegenerator(null);
        if (running != null) running.cancel();
        running = null;
        hideBar();
    }

    public void reloadFiles() {
        reloadConfig();
        YamlConfiguration bundled = bundled("config.yml");
        if (bundled != null) getConfig().setDefaults(bundled);
        settings = MapSettings.from(getConfig());
        YamlConfiguration p = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "palettes.yml"));
        // the palettes of an older jar, untouched: the sets of this jar are used instead
        if (Palettes.isOldDefault(p)) {
            YamlConfiguration bp = bundled("palettes.yml");
            if (bp != null) p = bp;
        }
        palettes = Palettes.load(p, getLogger());
        messages = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "messages.yml"));
        YamlConfiguration bm = bundled("messages.yml");
        if (bm != null) messages.setDefaults(bm);
        // lines of the first jar that changed: an untouched old line takes the new default
        if (messages.getStringList("learn-done").stream().anyMatch(l -> l.contains("khoét cửa"))) messages.set("learn-done", null);
        if (messages.getString("preview-done", "").contains("Spawn không có")) messages.set("preview-done", null);
        String px = messages.getString("prefix");
        if ("&8[&#7CFC9AGenMap&8] ".equals(px) || "&8(&#E09A00G&#E6AA1Ce&#ECB938n&#F3C954P&#F9D870v&#FFE88CP&8) ".equals(px) || "&8(&#E09A00G&#E6AA1CE&#ECB938N&#F3C954P&#F9D870V&#FFE88CP&8) ".equals(px) || "&8&l(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8&l)&8 ".equals(px) || "&8(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8)&8 ".equals(px) || "&8(&#E09A00&lG&#E6AA1C&le&#ECB938&ln&#F3C954&lP&#F9D870&lv&#FFE88C&lP&8)  ".equals(px)) messages.set("prefix", null);
    }

    private YamlConfiguration bundled(String name) {
        var in = getResource(name);
        if (in == null) return null;
        try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(r);
        } catch (IOException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ access

    public MapSettings settings() {
        return settings;
    }

    public Palettes palettes() {
        return palettes;
    }

    public History history() {
        return history;
    }

    public Library library() {
        return library;
    }

    public boolean busy() {
        return busy;
    }

    File libraryFile() {
        return new File(getDataFolder(), "data/library.bin");
    }

    /** The template world folder: plugins/GenMap/<template>, or the one world folder inside it. */
    File templateWorld() {
        File t = new File(getDataFolder(), settings.template());
        if (new File(t, "region").isDirectory()) return t;
        File[] kids = t.listFiles(File::isDirectory);
        if (kids != null) for (File k : kids) if (new File(k, "region").isDirectory()) return k;
        return null;
    }

    static GenCorePlugin core() {
        return GenCorePlugin.instance();
    }

    // ------------------------------------------------------------------ messages

    public String msg(String key, Object... ph) {
        String m = messages.getString(key, "");
        return m == null ? "" : Text.fill(m, ph);
    }

    public void send(CommandSender to, String key, Object... ph) {
        if (messages.isList(key)) {
            for (String line : Text.fill(messages.getStringList(key), ph)) to.sendMessage(Text.color(line));
            return;
        }
        String m = msg(key, ph);
        if (!m.isEmpty()) to.sendMessage(Text.color(messages.getString("prefix", "") + m));
    }

    private void broadcast(String key, Object... ph) {
        String m = msg(key, ph);
        if (m.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(Text.color(m));
        getLogger().info(Text.plain(m));
    }

    // ------------------------------------------------------------------ learning

    /** Spec from GenCore: grid, play area, spawn, no-build areas (untouched or kept). */
    Learner.Spec spec() {
        MapArea m = core().map();
        var s = core().settings();
        Grid grid = new Grid(m.gridX(), m.gridY(), m.gridZ());
        List<Box> untouched = new ArrayList<>();
        untouched.add(new Box("spawn", s.spawnMinX(), s.spawnMinY(), s.spawnMinZ(), s.spawnMaxX(), s.spawnMaxY(), s.spawnMaxZ()));
        List<Box> areas = new ArrayList<>();
        for (MapArea.Area a : m.areas()) {
            if (!a.world().equalsIgnoreCase(s.baseWorld())) continue;
            Box b = new Box(a.id(), a.minX(), a.minY(), a.minZ(), a.maxX(), a.maxY(), a.maxZ());
            if (settings.untouchedAreas().contains(a.id())) untouched.add(b);
            else areas.add(b);
        }
        return new Learner.Spec(grid, m.minX(), m.minZ(), m.maxX(), m.maxZ(), m.maxY(), settings.groundY(), untouched,
                areas, settings.minBlocks(), GenMapPlugin::unbreakable);
    }

    /** Solid blocks with a negative hardness (bedrock, barrier...), like GenCore's unbreakable rule. */
    static boolean unbreakable(String state) {
        int br = state.indexOf('[');
        Material mat = Material.matchMaterial(br > 0 ? state.substring(0, br) : state);
        return mat != null && mat.isBlock() && mat.isSolid() && mat.getHardness() < 0;
    }

    void learn(CommandSender by) {
        File world = templateWorld();
        if (world == null) {
            send(by, "no-template", "folder", "plugins/GenMap/" + settings.template());
            return;
        }
        busy = true;
        Learner.Spec spec = spec();
        send(by, "learn-start");
        long t0 = System.currentTimeMillis();
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Learner learner = new Learner();
                Library lib = learner.learn(spec, BlockSource.regionFolder(world));
                LibraryIO.save(lib, libraryFile());
                Learner.Report r = learner.report();
                Bukkit.getScheduler().runTask(this, () -> {
                    library = lib;
                    busy = false;
                    send(by, "learn-done", "pieces", r.pieces(), "fixed", r.closed(), "skipped", r.skipped(),
                            "pits", r.pitCells(), "groups", r.pitGroups(), "cells", r.cells(),
                            "seconds", (System.currentTimeMillis() - t0) / 1000);
                });
            } catch (IOException | RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Learning the template failed", ex);
                Bukkit.getScheduler().runTask(this, () -> {
                    busy = false;
                    send(by, "learn-failed", "error", String.valueOf(ex.getMessage()));
                });
            }
        });
    }

    /** The library was learned on the grid and play area GenCore has now. */
    boolean matchesCore(Library lib) {
        MapArea m = core().map();
        Grid g = new Grid(m.gridX(), m.gridY(), m.gridZ());
        return lib.grid().equals(g) && lib.cx0() == g.cellX(m.minX()) && lib.cx1() == g.cellX(m.maxX())
                && lib.cz0() == g.cellZ(m.minZ()) && lib.cz1() == g.cellZ(m.maxZ()) && lib.top() == g.cellY(m.maxY())
                && lib.ground() == g.cellY(settings.groundY());
    }

    // ------------------------------------------------------------------ making a map

    Planner.Spec plannerSpec(Library lib) {
        Procedural.Spec shells = new Procedural.Spec(settings.faces(), settings.floorChance(), settings.doorChance(),
                settings.windowChance(), settings.accentChance(), settings.lightsMin(), settings.lightsMax(),
                palettes.roleA(), palettes.roleB(), palettes.roleC());
        return settings.planner(shells, y -> lib.grid().cellY(y));
    }

    /**
     * Plans (off the main thread) and writes a map into {@code world}. {@code base}: the real base world (players
     * kept in spawn, bossbar for everybody); else a preview (bossbar for {@code admin} only).
     */
    void make(World world, long seed, Palette palette, boolean base, CommandSender admin, Consumer<Applier.Result> after) {
        make(world, seed, palette, base, false, admin, after);
    }

    void make(World world, long seed, Palette palette, boolean base, boolean withSpawn, CommandSender admin,
              Consumer<Applier.Result> after) {
        Library lib = library;
        Planner.Spec spec = plannerSpec(lib);
        write(world, palette, base, admin, "seed " + seed + ", palette " + palette.id(),
                () -> Planner.plan(lib, seed, spec, withSpawn), after);
    }

    /** The template map exactly as it is (its own colours) into {@code world} ({@link OriginalPlan}). */
    void makeOriginal(World world, boolean base, CommandSender admin, Consumer<Applier.Result> after) {
        Library lib = library;
        File tpl = templateWorld();
        Palette any = palettes.pick(new Random(0), List.of());
        write(world, any, base, admin, "original template map", () -> {
            if (tpl == null) throw new IllegalStateException("no template folder");
            try {
                return com.dex.genmap.gen.OriginalPlan.build(lib, BlockSource.regionFolder(tpl));
            } catch (IOException ex) {
                throw new IllegalStateException(ex);
            }
        }, after);
    }

    private void write(World world, Palette palette, boolean base, CommandSender admin, String what,
                       java.util.function.Supplier<Plan> planner, Consumer<Applier.Result> after) {
        Library lib = library;
        busy = true;
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            Plan plan;
            try {
                plan = planner.get();
            } catch (RuntimeException ex) {
                getLogger().log(Level.SEVERE, "Planning the map failed", ex);
                Bukkit.getScheduler().runTask(this, () -> {
                    busy = false;
                    after.accept(new Applier.Result(false, 0, 0, 0));
                });
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> {
                runningBase = base;
                if (base) moveToSpawn();
                showBar(base ? null : admin);
                running = new Applier(this, world, plan, palette, paint(lib), palettes.roleA(), palettes.roleB(),
                        palettes.roleC(),
                        settings.budgetMs(), settings.chunksInFlight(), settings.clearEntities(), this::progress, res -> {
                    running = null;
                    runningBase = false;
                    busy = false;
                    hideBar();
                    lockedTold.clear();
                    getLogger().info("Map written in " + world.getName() + ": " + what
                            + ", " + res.changed() + " block(s), " + res.chunks() + " chunk(s), " + res.millis() + " ms"
                            + (res.ok() ? "" : " (with errors)"));
                    after.accept(res);
                });
                running.start();
            });
        });
    }

    private Library bookOf;
    private String bookRoles;
    private FaceBook book;

    /** Face painting of {@code config.yml}, with the template's faces when it learns them (kept per library). */
    private FacePaint paint(Library lib) {
        FacePaint p = settings.paint();
        if (p == null || !p.learned()) return p;
        String roles = palettes.roleA() + "|" + palettes.roleB();
        if (book == null || bookOf != lib || !roles.equals(bookRoles)) {
            book = FaceBook.learn(lib.pieces(), palettes.roleA(), palettes.roleB());
            bookOf = lib;
            bookRoles = roles;
            getLogger().info("Faces learned from the template: " + book.size());
        }
        return p.withBook(book);
    }

    /** Weekly reset (GenCore): a new seed and a palette not used the last weeks. */
    @Override
    public boolean ready() {
        Library lib = library;
        return lib != null && !busy && matchesCore(lib) && Bukkit.getWorld(core().settings().baseWorld()) != null;
    }

    /** Result of the last {@link #regenerate} (GenCore keeps the server closed when it failed). */
    private volatile boolean lastOk = true;

    @Override
    public boolean lastOk() {
        return lastOk;
    }

    @Override
    public void regenerate(int week, Runnable done) {
        World w = Bukkit.getWorld(core().settings().baseWorld());
        if (!ready() || w == null) {
            getLogger().severe("GenMap is not ready: the map stays as it is");
            lastOk = false;
            done.run();
            return;
        }
        // owner 01/12/2026: weekly-mode original = the template map as it is every time (own colours)
        if ("original".equalsIgnoreCase(getConfig().getString("weekly-mode", "random").trim())) {
            broadcast("regen-start", "week", week, "palette", msg("original-name"));
            makeOriginal(w, true, null, res -> {
                broadcast(res.ok() ? "regen-done" : "regen-failed", "week", week, "palette", msg("original-name"));
                lastOk = res.ok();
                done.run();
            });
            return;
        }
        long seed = ThreadLocalRandom.current().nextLong();
        Palette pal = palettes.pick(new Random(seed), history.recentPalettes(week, settings.noRepeatWeeks()));
        broadcast("regen-start", "week", week, "palette", pal.name());
        make(w, seed, pal, true, null, res -> {
            if (res.ok()) {
                history.add(new History.Entry(week, seed, pal.id(), System.currentTimeMillis()));
                broadcast("regen-done", "week", week, "palette", pal.name());
            } else {
                broadcast("regen-failed");
            }
            lastOk = res.ok();
            done.run();
        });
    }

    /** /genmap restore: the template map as it is, on the real map. */
    void restoreNow(CommandSender by) {
        World w = Bukkit.getWorld(core().settings().baseWorld());
        if (w == null) return;
        int week = core().season().clock().week();
        send(by, "restore-start");
        broadcast("regen-start", "week", week, "palette", msg("original-name"));
        makeOriginal(w, true, by, res -> {
            if (res.ok()) {
                core().restoreSpawn().liveReset(System.currentTimeMillis());
                broadcast("regen-done", "week", week, "palette", msg("original-name"));
            } else {
                broadcast("regen-failed");
            }
            send(by, "generate-done", "changed", res.changed(), "seconds", res.millis() / 1000);
        });
    }

    /** Manual /genmap generate on the real map. */
    void generateNow(CommandSender by, long seed, Palette pal) {
        World w = Bukkit.getWorld(core().settings().baseWorld());
        if (w == null) return;
        int week = core().season().clock().week();
        send(by, "generate-start", "seed", seed, "palette", pal.name());
        broadcast("regen-start", "week", week, "palette", pal.name());
        make(w, seed, pal, true, by, res -> {
            if (res.ok()) {
                history.add(new History.Entry(week, seed, pal.id(), System.currentTimeMillis()));
                core().restoreSpawn().liveReset(System.currentTimeMillis());
                broadcast("regen-done", "week", week, "palette", pal.name());
            } else {
                broadcast("regen-failed");
            }
            send(by, "generate-done", "changed", res.changed(), "seconds", res.millis() / 1000);
        });
    }

    /** /genmap preview: an empty world of its own, with the same border. */
    void preview(CommandSender by, long seed, Palette pal) {
        // a preview written on another grid / play area (map moved, GenCore config changed): start from an empty world,
        // else its old blocks stay outside the new cells
        String layout = previewLayout();
        File marker = new File(new File(Bukkit.getWorldContainer(), settings.previewWorld()), "genmap-layout.txt");
        if (marker.getParentFile().isDirectory() && !layout.equals(readQuietly(marker))) {
            if (!dropPreview()) {
                send(by, "preview-close-failed");
                return;
            }
        }
        World w = previewWorld();
        if (w == null) return;
        try {
            java.nio.file.Files.writeString(marker.toPath(), layout);
        } catch (IOException ex) {
            getLogger().warning("Cannot write " + marker + ": " + ex.getMessage());
        }
        send(by, "preview-start", "seed", seed, "palette", pal.name());
        make(w, seed, pal, false, true, by, res -> {
            send(by, "preview-done", "changed", res.changed(), "seconds", res.millis() / 1000);
            if (by instanceof Player p && p.isOnline()) {
                MapArea m = core().map();
                p.teleport(new Location(w, m.centerX() + 72, settings.groundY() + 20, m.centerZ() + 72));
            }
        });
    }

    /**
     * /genmap preview close: everybody in the preview world goes back to the base world spawn, the world is unloaded
     * (not saved) and its folder deleted. Never the base world.
     */
    void closePreview(CommandSender by) {
        String name = settings.previewWorld();
        if (name == null || name.isBlank() || name.equalsIgnoreCase(core().settings().baseWorld())
                || (Bukkit.getWorld(name) == null && !new File(Bukkit.getWorldContainer(), name).isDirectory())) {
            send(by, "preview-none");
            return;
        }
        send(by, dropPreview() ? "preview-closed" : "preview-close-failed");
    }

    /** Players out to the base spawn, the preview world unloaded (not saved) and its folder deleted. */
    private boolean dropPreview() {
        String name = settings.previewWorld();
        if (name == null || name.isBlank() || name.equalsIgnoreCase(core().settings().baseWorld())) return false;
        World w = Bukkit.getWorld(name);
        File folder = new File(Bukkit.getWorldContainer(), name);
        if (w != null) {
            World base = Bukkit.getWorld(core().settings().baseWorld());
            Location to = base != null ? spawn(base) : Bukkit.getWorlds().get(0).getSpawnLocation();
            for (Player p : List.copyOf(w.getPlayers())) p.teleport(to);
            if (!Bukkit.unloadWorld(w, false)) return false;
        }
        try {
            if (folder.isDirectory()) {
                try (var paths = java.nio.file.Files.walk(folder.toPath())) {
                    for (java.nio.file.Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        java.nio.file.Files.deleteIfExists(p);
                    }
                }
            }
            return true;
        } catch (IOException ex) {
            getLogger().warning("Cannot delete " + folder + ": " + ex.getMessage());
            return false;
        }
    }

    /** Grid, play area and ground of the library the preview is written with. */
    private String previewLayout() {
        Library lib = library;
        if (lib == null) return "";
        return lib.grid().ox() + " " + lib.grid().oy() + " " + lib.grid().oz() + " " + lib.cx0() + " " + lib.cz0() + " "
                + lib.cx1() + " " + lib.cz1() + " " + lib.ground() + " " + lib.top();
    }

    private static String readQuietly(File f) {
        try {
            return f.isFile() ? java.nio.file.Files.readString(f.toPath()).trim() : "";
        } catch (IOException ex) {
            return "";
        }
    }

    World previewWorld() {
        World w = Bukkit.getWorld(settings.previewWorld());
        if (w == null) {
            w = new WorldCreator(settings.previewWorld()).generator(new ChunkGenerator() {
            }).generateStructures(false).createWorld();
        }
        if (w != null) {
            MapArea m = core().map();
            w.getWorldBorder().setCenter(m.centerX(), m.centerZ());
            w.getWorldBorder().setSize(m.borderSize());
        }
        return w;
    }

    // ------------------------------------------------------------------ players during a base run

    private boolean inBase(World w) {
        return w != null && w.getName().equalsIgnoreCase(core().settings().baseWorld());
    }

    private Location spawn(World w) {
        return w.getSpawnLocation().add(0.5, 0, 0.5);
    }

    private void moveToSpawn() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (inBase(p.getWorld()) && !core().rules().inSpawn(BlockPos.of(p.getLocation()))) p.teleport(spawn(p.getWorld()));
        }
    }

    private void tellLocked(Player p) {
        long now = System.currentTimeMillis();
        Long last = lockedTold.get(p.getUniqueId());
        if (last != null && now - last < 3000) return;
        lockedTold.put(p.getUniqueId(), now);
        int left = running == null ? -1 : running.secondsLeft();
        p.sendMessage(Text.color(left < 0 ? msg("locked-unknown") : msg("locked", "seconds", left)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!runningBase || event.getTo() == null) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX() && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        Player p = event.getPlayer();
        if (!inBase(p.getWorld()) || p.hasPermission("genmap.admin")) return;
        if (core().rules().inSpawn(BlockPos.of(event.getTo()))) return;
        event.setTo(core().rules().inSpawn(BlockPos.of(event.getFrom())) ? event.getFrom() : spawn(p.getWorld()));
        tellLocked(p);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!runningBase || event.getTo() == null || !inBase(event.getTo().getWorld())) return;
        if (event.getPlayer().hasPermission("genmap.admin")) return;
        if (core().rules().inSpawn(BlockPos.of(event.getTo()))) return;
        event.setCancelled(true);
        tellLocked(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (bar != null && runningBase) bar.addPlayer(event.getPlayer());
    }

    // ------------------------------------------------------------------ bossbar

    private void showBar(CommandSender only) {
        hideBar();
        if (!settings.bossbar()) return;
        BarColor color;
        try {
            color = BarColor.valueOf(settings.bossbarColor().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            color = BarColor.GREEN;
        }
        bar = Bukkit.createBossBar(Text.legacy(msg("bossbar", "percent", 0)), color, BarStyle.SOLID);
        bar.setProgress(0);
        if (only == null) {
            for (Player p : Bukkit.getOnlinePlayers()) bar.addPlayer(p);
        } else if (only instanceof Player p) {
            bar.addPlayer(p);
        }
    }

    private void progress(double p) {
        if (bar == null) return;
        double v = Math.max(0, Math.min(1, p));
        bar.setProgress(v);
        bar.setTitle(Text.legacy(msg("bossbar", "percent", (int) Math.floor(v * 100))));
    }

    private void hideBar() {
        if (bar != null) bar.removeAll();
        bar = null;
    }

    Applier running() {
        return running;
    }
}
