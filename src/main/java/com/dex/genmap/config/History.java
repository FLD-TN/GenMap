package com.dex.genmap.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** {@code data/history.yml}: seed and palette of every week the map was made (to make one again). */
public final class History {

    public record Entry(int week, long seed, String palette, long at) {
    }

    private final File file;
    private final TreeMap<Integer, Entry> weeks = new TreeMap<>();

    public History(File file) {
        this.file = file;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("weeks");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            try {
                int w = Integer.parseInt(k);
                weeks.put(w, new Entry(w, s.getLong(k + ".seed"), s.getString(k + ".palette", ""), s.getLong(k + ".at")));
            } catch (NumberFormatException ignored) {
                // not a week
            }
        }
    }

    public void add(Entry e) {
        weeks.put(e.week(), e);
        YamlConfiguration y = new YamlConfiguration();
        for (Entry x : weeks.values()) {
            String p = "weeks." + x.week() + ".";
            y.set(p + "seed", x.seed());
            y.set(p + "palette", x.palette());
            y.set(p + "at", x.at());
        }
        try {
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            throw new IllegalStateException("cannot save " + file + ": " + ex.getMessage(), ex);
        }
    }

    public Entry week(int week) {
        return weeks.get(week);
    }

    public Entry last() {
        return weeks.isEmpty() ? null : weeks.lastEntry().getValue();
    }

    /** Palettes of the newest {@code n} weeks before {@code week}. */
    public List<String> recentPalettes(int week, int n) {
        List<String> out = new ArrayList<>();
        for (Entry e : weeks.headMap(week, false).descendingMap().values()) {
            if (out.size() >= n) break;
            out.add(e.palette());
        }
        return out;
    }
}
