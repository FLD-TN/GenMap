package com.dex.genmap.config;

import com.dex.genmap.gen.FacePaint;
import com.dex.genmap.gen.Planner;
import com.dex.genmap.gen.Procedural;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** {@code config.yml} of GenMap (bundled values as defaults). */
public record MapSettings(String template, int groundY, int minBlocks, List<String> untouchedAreas,
                          double randomShare, int[] faces, double floorChance, double doorChance, double windowChance,
                          double accentChance, int lightsMin, int lightsMax, boolean rotate, boolean mirror,
                          Map<Integer, Double> densityByY, boolean pits, int pitGap, int pitTries,
                          int budgetMs, int chunksInFlight, boolean clearEntities,
                          boolean bossbar, String bossbarColor, int noRepeatWeeks, String previewWorld,
                          FacePaint paint) {

    public static MapSettings from(FileConfiguration c) {
        int[] faces = new int[6];
        ConfigurationSection f = c.getConfigurationSection("random-shells.faces");
        for (int n = 1; n <= 5; n++) faces[n] = f == null ? (n >= 4 ? 30 : 10) : Math.max(0, f.getInt(String.valueOf(n), 0));
        Map<Integer, Double> density = new HashMap<>();
        ConfigurationSection d = c.getConfigurationSection("density");
        if (d != null) {
            for (String k : d.getKeys(false)) {
                try {
                    density.put(Integer.parseInt(k.trim()), Math.max(0, Math.min(1, d.getDouble(k))));
                } catch (NumberFormatException ignored) {
                    // not a y
                }
            }
        }
        int groundY = c.getInt("ground-y", 79);
        // 83 = map Main before it was moved onto chunks (17/11)
        if (groundY == 83) groundY = 79;
        return new MapSettings(c.getString("template", "template"), groundY,
                Math.max(1, c.getInt("learn.min-blocks", 30)), c.getStringList("untouched-areas"),
                clamp(c.getDouble("random-shells.share", 0.3)), faces, clamp(c.getDouble("random-shells.floor-chance", 0.85)),
                oldDefault(c.getDouble("random-shells.door-chance", 0), 0.4),
                oldDefault(c.getDouble("random-shells.window-chance", 0), 0.3),
                clamp(c.getDouble("random-shells.accent-chance", 0.08)), Math.max(0, c.getInt("random-shells.lights.min", 2)),
                Math.max(0, c.getInt("random-shells.lights.max", 4)), c.getBoolean("transform.rotate", true),
                c.getBoolean("transform.mirror", true), density, c.getBoolean("pits.enabled", true),
                Math.max(0, c.getInt("pits.gap-cubes", 1)), Math.max(1, c.getInt("pits.tries", 400)),
                Math.max(1, c.getInt("apply.budget-ms", 25)), Math.max(1, c.getInt("apply.chunks-in-flight", 8)),
                c.getBoolean("apply.clear-entities", true), c.getBoolean("bossbar.enabled", true),
                c.getString("bossbar.color", "GREEN"), Math.max(0, c.getInt("palette.no-repeat-weeks", 2)),
                c.getString("preview-world", "genmap_preview"), paint(c));
    }

    /** {@code paint}: frame + face patterns of the week's cubes; {@code null} = template look, palette remap only. */
    private static FacePaint paint(FileConfiguration c) {
        if (!c.getBoolean("paint.enabled", true)) return null;
        Map<String, Integer> w = FacePaint.defaultWeights();
        ConfigurationSection p = c.getConfigurationSection("paint.patterns");
        if (p != null) {
            Map<String, Integer> own = new java.util.LinkedHashMap<>();
            for (String k : p.getKeys(false)) own.put(k, Math.max(0, p.getInt(k)));
            if (own.values().stream().anyMatch(v -> v > 0)) w = own;
        }
        return new FacePaint(c.getDouble("paint.plain-chance", 0.03), w);
    }

    /** The first jar wrote 0.4 / 0.3 (doors, windows) into config.yml: that old default now reads as 0. */
    private static double oldDefault(double v, double old) {
        return Math.abs(v - old) < 1e-9 ? 0 : clamp(v);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Planner settings; density keys are y of a layer's floor, turned into cube layers by {@code layerOfY}. */
    public Planner.Spec planner(Procedural.Spec shells, java.util.function.IntUnaryOperator layerOfY) {
        Map<Integer, Double> byLayer = new HashMap<>();
        for (Map.Entry<Integer, Double> e : densityByY.entrySet()) byLayer.put(layerOfY.applyAsInt(e.getKey()), e.getValue());
        return new Planner.Spec(randomShare, rotate, mirror, pits, pitGap, pitTries, byLayer, shells);
    }
}
