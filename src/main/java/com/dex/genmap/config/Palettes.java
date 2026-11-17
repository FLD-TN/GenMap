package com.dex.genmap.config;

import com.dex.genmap.gen.Palette;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.logging.Logger;

/** {@code palettes.yml}: the 3 template roles and the colour sets. */
public final class Palettes {

    private final String roleA;
    private final String roleB;
    private final String roleC;
    private final Map<String, Palette> sets;

    private Palettes(String a, String b, String c, Map<String, Palette> sets) {
        this.roleA = a;
        this.roleB = b;
        this.roleC = c;
        this.sets = sets;
    }

    public static Palettes load(YamlConfiguration y, Logger log) {
        String a = name(y.getString("roles.a", "minecraft:lime_terracotta"));
        String b = name(y.getString("roles.b", "minecraft:lime_concrete"));
        String c = name(y.getString("roles.c", "minecraft:cyan_terracotta"));
        Map<String, Palette> sets = new LinkedHashMap<>();
        ConfigurationSection s = y.getConfigurationSection("palettes");
        if (s != null) {
            for (String id : s.getKeys(false)) {
                ConfigurationSection p = s.getConfigurationSection(id);
                if (p == null) continue;
                sets.put(id, new Palette(id, p.getString("name", id), name(p.getString("a", a)), name(p.getString("b", b)),
                        name(p.getString("c", c))));
            }
        }
        if (sets.isEmpty()) {
            if (log != null) log.warning("palettes.yml has no palette: the template colours are used");
            sets.put("template", new Palette("template", "Gốc", a, b, c));
        }
        return new Palettes(a, b, c, sets);
    }

    /** palette id -> a, b, c of the first jar (mixed colours, replaced 17/11 by one colour per set). */
    private static final Map<String, List<String>> FIRST = Map.of(
            "rung-xanh", List.of("lime_terracotta", "lime_concrete", "cyan_terracotta"),
            "hoang-hon", List.of("orange_terracotta", "orange_concrete", "red_terracotta"),
            "hoa-anh-dao", List.of("pink_terracotta", "pink_concrete", "magenta_terracotta"),
            "tim-dem", List.of("purple_terracotta", "purple_concrete", "gray_terracotta"),
            "sa-mac", List.of("white_terracotta", "yellow_concrete", "brown_terracotta"),
            "bang-gia", List.of("white_concrete", "light_blue_concrete", "light_gray_terracotta"));

    /** palette id -> a, b, c of the second jar (17/11: green and cyan, replaced the same day by pink, magenta, purple). */
    private static final Map<String, List<String>> SECOND = Map.of(
            "rung-xanh", List.of("lime_terracotta", "lime_concrete", "cyan_terracotta"),
            "vang", List.of("yellow_terracotta", "yellow_concrete", "yellow_terracotta"),
            "do", List.of("red_terracotta", "red_concrete", "red_terracotta"),
            "cam", List.of("orange_terracotta", "orange_concrete", "orange_terracotta"),
            "xanh-la", List.of("green_terracotta", "green_concrete", "green_terracotta"),
            "xanh-ngoc", List.of("cyan_terracotta", "cyan_concrete", "cyan_terracotta"));

    /** palette id -> a, b, c of the third jar (17/11: frame in the palette colour, now cyan terracotta everywhere). */
    private static final Map<String, List<String>> THIRD = Map.of(
            "rung-xanh", List.of("lime_terracotta", "lime_concrete", "cyan_terracotta"),
            "vang", List.of("yellow_terracotta", "yellow_concrete", "yellow_terracotta"),
            "do", List.of("red_terracotta", "red_concrete", "red_terracotta"),
            "hong", List.of("pink_terracotta", "pink_concrete", "pink_terracotta"),
            "cam", List.of("orange_terracotta", "orange_concrete", "orange_terracotta"),
            "tim-hong", List.of("magenta_terracotta", "magenta_concrete", "magenta_terracotta"),
            "tim", List.of("purple_terracotta", "purple_concrete", "purple_terracotta"));

    /** The server file still holds exactly the palettes of an older jar (never edited): the jar's sets are used. */
    public static boolean isOldDefault(YamlConfiguration y) {
        return same(y, FIRST) || same(y, SECOND) || same(y, THIRD);
    }

    private static boolean same(YamlConfiguration y, Map<String, List<String>> old) {
        ConfigurationSection s = y.getConfigurationSection("palettes");
        if (s == null || !s.getKeys(false).equals(old.keySet())) return false;
        for (Map.Entry<String, List<String>> e : old.entrySet()) {
            ConfigurationSection p = s.getConfigurationSection(e.getKey());
            if (p == null) return false;
            List<String> v = e.getValue();
            if (!name(p.getString("a")).equals(name(v.get(0))) || !name(p.getString("b")).equals(name(v.get(1)))
                    || !name(p.getString("c")).equals(name(v.get(2)))) return false;
        }
        return true;
    }

    /** "lime_terracotta" -> "minecraft:lime_terracotta". */
    static String name(String s) {
        s = s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }

    public String roleA() {
        return roleA;
    }

    public String roleB() {
        return roleB;
    }

    public String roleC() {
        return roleC;
    }

    public Palette get(String id) {
        return id == null ? null : sets.get(id);
    }

    public List<String> ids() {
        return new ArrayList<>(sets.keySet());
    }

    /** A random set that is not one of {@code recent} (unless every set is recent). */
    public Palette pick(Random r, List<String> recent) {
        List<Palette> pool = new ArrayList<>();
        for (Palette p : sets.values()) if (!recent.contains(p.id())) pool.add(p);
        if (pool.isEmpty()) pool.addAll(sets.values());
        return pool.get(r.nextInt(pool.size()));
    }
}
