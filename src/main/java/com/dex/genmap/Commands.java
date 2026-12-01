package com.dex.genmap;

import com.dex.genmap.config.History;
import com.dex.genmap.gen.Palette;
import com.dex.genmap.model.Library;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** {@code /genmap learn | preview [seed] [palette] | generate [seed] [palette] confirm | info | palettes | reload}. */
final class Commands implements TabExecutor {

    private final GenMapPlugin plugin;

    Commands(GenMapPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!s.hasPermission("genmap.admin")) {
            plugin.send(s, "no-permission");
            return true;
        }
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "learn" -> {
                if (plugin.busy()) {
                    plugin.send(s, "busy");
                    return true;
                }
                plugin.learn(s);
            }
            case "preview", "generate" -> {
                if (sub.equals("preview") && a.length > 1 && (a[1].equalsIgnoreCase("close") || a[1].equalsIgnoreCase("off"))) {
                    if (plugin.busy()) {
                        plugin.send(s, "busy");
                        return true;
                    }
                    plugin.closePreview(s);
                    return true;
                }
                run(s, sub.equals("generate"), a);
            }
            case "restore" -> restore(s, a);
            case "info" -> info(s);
            case "palettes" -> plugin.send(s, "palettes", "list", String.join(", ", plugin.palettes().ids()));
            case "reload" -> {
                plugin.reloadFiles();
                plugin.send(s, "reloaded");
            }
            default -> plugin.send(s, "usage");
        }
        return true;
    }

    private void run(CommandSender s, boolean real, String[] a) {
        if (plugin.busy()) {
            plugin.send(s, "busy");
            return;
        }
        Library lib = plugin.library();
        if (lib == null) {
            plugin.send(s, "no-library", "template", plugin.settings().template());
            return;
        }
        if (!plugin.matchesCore(lib)) {
            plugin.send(s, "grid-changed");
            return;
        }
        List<String> args = new ArrayList<>(List.of(a).subList(1, a.length));
        boolean confirm = args.removeIf(x -> x.equalsIgnoreCase("confirm"));
        Long seed = null;
        String paletteId = null;
        for (String x : args) {
            try {
                seed = Long.parseLong(x);
            } catch (NumberFormatException ex) {
                if (plugin.palettes().get(x) == null) {
                    plugin.send(s, x.matches("-?\\d+") ? "bad-seed" : "unknown-palette", "palette", x);
                    return;
                }
                paletteId = x;
            }
        }
        long sd = seed != null ? seed : ThreadLocalRandom.current().nextLong();
        Palette pal = paletteId != null ? plugin.palettes().get(paletteId) : plugin.palettes().pick(new Random(sd), List.of());
        if (!real) {
            plugin.preview(s, sd, pal);
            return;
        }
        int claimed = GenMapPlugin.core().cubes().all().size();
        if (claimed > 0) {
            plugin.send(s, "cubes-claimed", "count", claimed);
            return;
        }
        if (!confirm) {
            plugin.send(s, "confirm");
            return;
        }
        plugin.generateNow(s, sd, pal);
    }

    /** /genmap restore confirm: the base map back to the template exactly (its own colours). */
    private void restore(CommandSender s, String[] a) {
        if (plugin.busy()) {
            plugin.send(s, "busy");
            return;
        }
        Library lib = plugin.library();
        if (lib == null) {
            plugin.send(s, "no-library", "template", plugin.settings().template());
            return;
        }
        if (!plugin.matchesCore(lib)) {
            plugin.send(s, "grid-changed");
            return;
        }
        if (plugin.templateWorld() == null) {
            plugin.send(s, "no-template", "folder", "plugins/GenMap/" + plugin.settings().template());
            return;
        }
        int claimed = GenMapPlugin.core().cubes().all().size();
        if (claimed > 0) {
            plugin.send(s, "cubes-claimed", "count", claimed);
            return;
        }
        boolean confirm = a.length > 1 && a[a.length - 1].equalsIgnoreCase("confirm");
        if (!confirm) {
            plugin.send(s, "restore-confirm");
            return;
        }
        plugin.restoreNow(s);
    }

    private void info(CommandSender s) {
        Library lib = plugin.library();
        int week = GenMapPlugin.core().season().clock().week();
        History.Entry e = plugin.history().week(week);
        if (e == null) e = plugin.history().last();
        Palette p = e == null ? null : plugin.palettes().get(e.palette());
        var running = plugin.running();
        plugin.send(s, "info", "pieces", lib == null ? 0 : lib.pieces().size(), "groups", lib == null ? 0 : lib.pits().size(),
                "library", lib == null ? "chưa học" : plugin.matchesCore(lib) ? "khớp GenCore" : "lưới GenCore đã đổi",
                "week", e == null ? week : e.week(), "seed", e == null ? "-" : e.seed(),
                "palette", p == null ? (e == null ? "-" : e.palette()) : p.name(),
                "running", running == null ? (plugin.busy() ? "đang chuẩn bị" : "không")
                        : (int) Math.floor(running.progress() * 100) + "%");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (!s.hasPermission("genmap.admin")) return List.of();
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            for (String x : List.of("learn", "preview", "generate", "restore", "info", "palettes", "reload")) {
                if (x.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(x);
            }
        } else if (a.length >= 2 && (a[0].equalsIgnoreCase("preview") || a[0].equalsIgnoreCase("generate"))) {
            for (String id : plugin.palettes().ids()) if (id.startsWith(a[a.length - 1].toLowerCase(Locale.ROOT))) out.add(id);
            if (a.length == 2 && a[0].equalsIgnoreCase("preview") && "close".startsWith(a[1].toLowerCase(Locale.ROOT))) out.add("close");
            if (a[0].equalsIgnoreCase("generate") && "confirm".startsWith(a[a.length - 1].toLowerCase(Locale.ROOT))) out.add("confirm");
        } else if (a.length == 2 && a[0].equalsIgnoreCase("restore") && "confirm".startsWith(a[1].toLowerCase(Locale.ROOT))) {
            out.add("confirm");
        }
        return out;
    }
}
