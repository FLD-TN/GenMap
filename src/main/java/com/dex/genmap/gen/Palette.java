package com.dex.genmap.gen;

/**
 * Colours of one week: the 3 blocks of the template ({@code roleA} wall, {@code roleB} trim, {@code roleC} accent)
 * are replaced by {@code a}, {@code b}, {@code c}. Every other block (roads, decorations) stays.
 */
public record Palette(String id, String name, String a, String b, String c) {

    public String remap(String state, String roleA, String roleB, String roleC) {
        if (state.equals(roleA)) return a;
        if (state.equals(roleB)) return b;
        if (state.equals(roleC)) return c;
        return state;
    }
}
