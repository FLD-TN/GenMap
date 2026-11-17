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
        assertTrue(Palettes.isFirstDefault(y));
        y.set("palettes.sa-mac.b", "minecraft:sand");
        assertFalse(Palettes.isFirstDefault(y), "edited by hand: kept");

        YamlConfiguration bundled = new YamlConfiguration();
        try (var in = new InputStreamReader(PalettesTest.class.getClassLoader().getResourceAsStream("palettes.yml"),
                StandardCharsets.UTF_8)) {
            bundled.load(in);
        }
        Palettes p = Palettes.load(bundled, null);
        assertEquals(6, p.ids().size());
        // one colour per set: wall and trim of the same colour
        for (String id : p.ids()) {
            String a = p.get(id).a().replace("_terracotta", "");
            String b = p.get(id).b().replace("_concrete", "");
            assertEquals(a, b, id);
        }
    }
}
