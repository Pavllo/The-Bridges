package com.mineplexbridges.generator.arch;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The coherent block palette of one map: every structure on the map draws from these roles only. */
public final class Style {

    private static final Set<String> ROLES = Set.of("surface", "soil", "rock", "shore", "path", "wall", "aged", "trim", "pillar", "floor",
            "roof", "fence", "glass", "lamp", "glow", "accent", "log", "leaves", "plank", "rail");

    private final Map<String, String> blocks;

    private Style(Map<String, String> blocks) {
        this.blocks = blocks;
    }

    /** Pairs are {@code role=block}. Roles that are left out inherit from a related role. */
    public static Style of(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            String role = pair.substring(0, eq);
            if (!ROLES.contains(role)) {
                throw new IllegalArgumentException("Unknown style role " + role);
            }
            map.put(role, pair.substring(eq + 1));
        }
        map.putIfAbsent("surface", "grass_block");
        map.putIfAbsent("soil", "dirt");
        map.putIfAbsent("rock", "stone");
        map.putIfAbsent("shore", map.get("surface"));
        map.putIfAbsent("path", "gravel");
        map.putIfAbsent("wall", "stone_bricks");
        map.putIfAbsent("aged", map.get("wall"));
        map.putIfAbsent("trim", map.get("wall"));
        map.putIfAbsent("log", "oak_log");
        map.putIfAbsent("pillar", map.get("log"));
        map.putIfAbsent("plank", "oak_planks");
        map.putIfAbsent("floor", map.get("plank"));
        map.putIfAbsent("roof", "spruce");
        map.putIfAbsent("fence", "oak_fence");
        map.putIfAbsent("rail", map.get("fence"));
        map.putIfAbsent("glass", "glass_pane");
        map.putIfAbsent("lamp", "lantern");
        map.putIfAbsent("glow", "glowstone");
        map.putIfAbsent("accent", map.get("trim"));
        map.putIfAbsent("leaves", "oak_leaves");
        return new Style(Map.copyOf(map));
    }

    private String get(String role) {
        return blocks.get(role);
    }

    public String surface() { return get("surface"); }

    public String soil() { return get("soil"); }

    public String rock() { return get("rock"); }

    public String shore() { return get("shore"); }

    public String path() { return get("path"); }

    public String wall() { return get("wall"); }

    public String aged() { return get("aged"); }

    public String trim() { return get("trim"); }

    public String pillar() { return get("pillar"); }

    public String floor() { return get("floor"); }

    public String fence() { return get("fence"); }

    public String rail() { return get("rail"); }

    public String glass() { return get("glass"); }

    public String lamp() { return get("lamp"); }

    public String glow() { return get("glow"); }

    public String accent() { return get("accent"); }

    public String log() { return get("log"); }

    public String leaves() { return get("leaves"); }

    public String plank() { return get("plank"); }

    /** Stairs of the roof material family, e.g. {@code dark_oak} or {@code deepslate_tile}. */
    public String roofStairs(String facing) {
        return get("roof") + "_stairs[facing=" + facing + "]";
    }

    public String roofSlab() {
        return get("roof") + "_slab";
    }

    public String roofSlabTop() {
        return get("roof") + "_slab[type=top]";
    }

    /** A full block of the roof family, built from a double slab so that every family has one. */
    public String roofBlock() {
        return get("roof") + "_slab[type=double]";
    }

}
