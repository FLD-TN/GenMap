package com.dex.genmap;

import com.dex.genmap.config.Palettes;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PalettesTest {

    @Test
    void firstJarPalettesAreReplaced() throws Exception {
        String first = "palettes:\n"
                + "  rung-xanh: {name: a, a: minecraft:lime_terracotta, b: minecraft:lime_concrete, c: minecraft:cyan_terracotta}\n"
                + "  hoang-hon: {name: b, a: minecraft:orange_terracotta, b: minecraft:orange_concrete, c: minecraft:red_terracotta}\n"
                + "  hoa-anh-dao: {name: c, a: minecraft:pink_terracotta, b: minecraft:pink_concrete, c: minecraft:magenta_terracotta}\n"
                + "  tim-dem: {name: d, a: minecraft:purple_terracotta, b: minecraft:purple_concrete, c: minecraft:gray_terracotta}\n"
                + "  sa-mac: {name: e, a: minecraft:white_terracotta, b: minecraft:yellow_concrete, c: minecraft:brown_terracotta}\n"
                + "  bang-gia: {name: f, a: minecraft:white_concrete, b: minecraft:light_blue_concrete, c: minecraft:light_gray_terracotta}\n";
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(first);
        assertTrue(Palettes.isOldDefault(y));
        y.set("palettes.sa-mac.b", "minecraft:sand");
        assertFalse(Palettes.isOldDefault(y), "edited by hand: kept");

        String second = "palettes:\n"
                + "  rung-xanh: {name: a, a: lime_terracotta, b: lime_concrete, c: cyan_terracotta}\n"
                + "  vang: {name: b, a: yellow_terracotta, b: yellow_concrete, c: yellow_terracotta}\n"
                + "  do: {name: c, a: red_terracotta, b: red_concrete, c: red_terracotta}\n"
                + "  cam: {name: d, a: orange_terracotta, b: orange_concrete, c: orange_terracotta}\n"
                + "  xanh-la: {name: e, a: green_terracotta, b: green_concrete, c: green_terracotta}\n"
                + "  xanh-ngoc: {name: f, a: cyan_terracotta, b: cyan_concrete, c: cyan_terracotta}\n";
        YamlConfiguration y2 = new YamlConfiguration();
        y2.loadFromString(second);
        assertTrue(Palettes.isOldDefault(y2), "second jar sets: replaced too");

        YamlConfiguration bundled = new YamlConfiguration();
        try (var in = new InputStreamReader(PalettesTest.class.getClassLoader().getResourceAsStream("palettes.yml"),
                StandardCharsets.UTF_8)) {
            bundled.load(in);
        }
        Palettes p = Palettes.load(bundled, null);
        assertEquals(java.util.List.of("rung-xanh", "vang", "do", "hong", "cam", "tim-hong", "tim"), p.ids());
        // one colour per set: wall and trim of the same colour
        for (String id : p.ids()) {
            String a = p.get(id).a().replace("_terracotta", "");
            String b = p.get(id).b().replace("_concrete", "");
            assertEquals(a, b, id);
        }
    }
}
