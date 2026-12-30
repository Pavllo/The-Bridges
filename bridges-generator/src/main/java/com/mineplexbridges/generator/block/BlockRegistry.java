package com.mineplexbridges.generator.block;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vanilla block names, properties and defaults for Minecraft 1.21.11, taken from the server's own data report.
 * Every generated state is checked against it, so a misspelled material fails generation instead of a paste.
 */
public final class BlockRegistry {

    public record Property(String name, String defaultValue, Set<String> values) { }

    public record Block(String name, int color, List<Property> properties) { }

    private static final Set<String> FLUIDS = Set.of("water", "lava");
    private static final Set<String> PLANTS = Set.of("air", "cave_air", "void_air", "short_grass", "tall_grass", "fern", "large_fern",
            "dead_bush", "bush", "firefly_bush", "short_dry_grass", "tall_dry_grass", "dandelion", "poppy", "blue_orchid", "allium",
            "azure_bluet", "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose", "sunflower", "lilac", "rose_bush", "peony",
            "wheat", "carrots", "potatoes", "beetroots", "sugar_cane", "brown_mushroom", "red_mushroom", "crimson_roots", "warped_roots",
            "crimson_fungus", "warped_fungus", "nether_sprouts", "vine", "glow_lichen", "sculk_vein", "resin_clump", "pink_petals",
            "wildflowers", "leaf_litter", "torchflower", "pitcher_plant", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "hanging_roots",
            "cave_vines", "cave_vines_plant", "weeping_vines", "weeping_vines_plant", "twisting_vines", "twisting_vines_plant", "spore_blossom",
            "pale_hanging_moss", "open_eyeblossom", "closed_eyeblossom", "torch", "wall_torch", "soul_torch", "soul_wall_torch", "copper_torch",
            "copper_wall_torch", "redstone_torch", "redstone_wall_torch", "rail", "powered_rail", "lever", "tripwire", "ladder", "snow",
            "moss_carpet", "pale_moss_carpet", "sweet_berry_bush", "small_dripleaf", "cactus_flower", "structure_void", "cobweb", "fire", "soul_fire");

    private final Map<String, Block> blocks = new HashMap<>();

    public BlockRegistry() {
        try (InputStream in = BlockRegistry.class.getResourceAsStream("/generator/blocks-1.21.11.txt")) {
            if (in == null) {
                throw new IllegalStateException("Block registry resource is missing");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.split("\\|", -1);
                List<Property> properties = new ArrayList<>();
                if (!parts[2].isEmpty()) {
                    for (String raw : parts[2].split(";")) {
                        int eq = raw.indexOf('=');
                        int colon = raw.indexOf(':');
                        properties.add(new Property(raw.substring(0, eq), raw.substring(eq + 1, colon),
                                Set.of(raw.substring(colon + 1).split(","))));
                    }
                }
                blocks.put(parts[0], new Block(parts[0], color(parts[0], Integer.parseInt(parts[1], 16)), List.copyOf(properties)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int color(String name, int fallback) {
        String[][] dyes = {{"light_blue", "3aafd9"}, {"light_gray", "8e8e86"}, {"white", "e9ecec"}, {"orange", "f07613"}, {"magenta", "bd44b3"},
            {"yellow", "f8c527"}, {"lime", "70b919"}, {"pink", "ed8dac"}, {"gray", "3e4447"}, {"cyan", "158991"}, {"purple", "792aac"},
            {"blue", "35399d"}, {"brown", "724728"}, {"green", "546d1b"}, {"red", "a12722"}, {"black", "141519"}};
        if (name.endsWith("_banner") || name.endsWith("_bed") || name.endsWith("_carpet") && !name.contains("moss")) {
            for (String[] dye : dyes) {
                if (name.startsWith(dye[0])) {
                    return Integer.parseInt(dye[1], 16);
                }
            }
        }
        return fallback;
    }

    public boolean exists(String name) {
        return blocks.containsKey(name);
    }

    public Block block(String name) {
        Block block = blocks.get(name);
        if (block == null) {
            throw new IllegalArgumentException("Unknown block: " + name);
        }
        return block;
    }

    public int size() {
        return blocks.size();
    }

    /** Collision classes used by the walkability check. */
    public enum Shape { EMPTY, FLUID, LOW, SOLID, TALL }

    public Shape shape(String name, Map<String, String> properties) {
        if (FLUIDS.contains(name)) {
            return Shape.FLUID;
        }
        if (PLANTS.contains(name) || name.endsWith("_sapling") || name.endsWith("_tulip") || name.endsWith("_banner") || name.endsWith("_sign")
                || name.endsWith("_button") || name.endsWith("_pressure_plate") || name.endsWith("_coral") || name.endsWith("_fan")
                || name.endsWith("_wall_fan") || "true".equals(properties.get("open"))) {
            return Shape.EMPTY;
        }
        if (name.endsWith("_slab") && "bottom".equals(properties.get("type")) || name.endsWith("_carpet") || name.endsWith("_bed")) {
            return Shape.LOW;
        }
        if (name.endsWith("_fence") || name.endsWith("_wall") || name.endsWith("_fence_gate")) {
            return Shape.TALL;
        }
        return Shape.SOLID;
    }

    /** Full opaque cubes only, used for fence and pane connections. */
    public boolean isFullCube(String name) {
        String[] partial = {"_slab", "_stairs", "_fence", "_fence_gate", "_wall", "_pane", "_bars", "_door", "_trapdoor", "_chain", "lantern",
            "_leaves", "_rod", "chest", "campfire", "_bud", "_cluster", "_carpet", "_bed", "candle", "_head", "_skull", "_pot", "bell", "anvil",
            "cauldron", "stonecutter", "grindstone", "enchanting_table", "lectern", "conduit", "chorus_plant", "chorus_flower", "pointed_dripstone",
            "cactus", "bamboo", "hopper", "brewing_stand", "_shelf", "scaffolding", "azalea", "dripleaf", "lily_pad", "composter", "dragon_egg",
            "farmland", "dirt_path", "daylight_detector", "end_portal_frame", "copper_golem_statue", "cake", "barrier"};
        for (String suffix : partial) {
            if (name.endsWith(suffix)) {
                return name.equals("sea_lantern") || name.equals("jack_o_lantern") || name.equals("bookshelf");
            }
        }
        return shape(name, Map.of()) == Shape.SOLID;
    }
}
