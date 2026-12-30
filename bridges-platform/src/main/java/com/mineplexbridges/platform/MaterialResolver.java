package com.mineplexbridges.platform;

import org.bukkit.Material;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/** Finds materials by name. Names this server does not know are replaced by a similar material. */
public final class MaterialResolver {

    /** First matching fragment wins, so specific entries come first. */
    private static final Map<String, String> FALLBACKS = new LinkedHashMap<>();

    static {
        String[][] rules = {
                {"PALE_OAK", "BIRCH"}, {"PALE_MOSS", "MOSS"}, {"PALE_HANGING_MOSS", "AIR"}, {"EYEBLOSSOM", "WHITE_TULIP"}, {"RESIN_BRICK", "BRICK"},
                {"RESIN", "ORANGE_TERRACOTTA"}, {"CHERRY", "ACACIA"}, {"WAXED_", ""}, {"COPPER_BULB", "REDSTONE_LAMP"}, {"COPPER_GRATE", "IRON_BARS"},
                {"CHISELED_TUFF", "CHISELED_DEEPSLATE"}, {"TUFF_BRICK", "DEEPSLATE_BRICK"}, {"POLISHED_TUFF", "POLISHED_DEEPSLATE"}, {"SHELF", "BOOKSHELF"},
                {"TRIAL_SPAWNER", "IRON_BLOCK"}, {"VAULT", "LODESTONE"}, {"COPPER_LANTERN", "LANTERN"}, {"COPPER_CHAIN", "IRON_CHAIN"}, {"COPPER_TORCH", "TORCH"},
                {"LEAF_LITTER", "AIR"}, {"WILDFLOWERS", "DANDELION"}, {"FIREFLY_BUSH", "FERN"}, {"IRON_CHAIN", "CHAIN"}, {"_SPEAR", "_SWORD"}};
        for (String[] rule : rules) {
            FALLBACKS.put(rule[0], rule[1]);
        }
    }

    private final Logger logger;
    private final Set<String> reported = new HashSet<>();

    public MaterialResolver(Logger logger) {
        this.logger = logger;
    }

    /** The material, a similar one, or null when there is nothing comparable. */
    public Material find(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String key = name.trim().toUpperCase(Locale.ROOT).replace("MINECRAFT:", "").replace('-', '_').replace(' ', '_');
        Material direct = Material.getMaterial(key);
        if (direct != null) {
            return direct;
        }
        String current = key;
        for (Map.Entry<String, String> rule : FALLBACKS.entrySet()) {
            if (current.contains(rule.getKey())) {
                current = rule.getValue().equals("AIR") ? "AIR" : current.replace(rule.getKey(), rule.getValue());
                Material material = Material.getMaterial(current);
                if (material != null) {
                    return material;
                }
            }
        }
        return null;
    }

    public Material resolve(String name, Material fallback) {
        Material material = find(name);
        if (material == null) {
            if (reported.add(String.valueOf(name))) {
                logger.warning("Unknown material '" + name + "', using " + fallback);
            }
            return fallback;
        }
        return material;
    }
}
