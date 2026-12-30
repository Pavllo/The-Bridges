package com.mineplexbridges.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** One entry of kits.yml. */
public final class KitDefinition {

    public record StartItem(String material, int amount, Map<String, Integer> enchantments, boolean unbreakable) { }

    public final String id;
    public final boolean enabled;
    public final String category;
    public final String icon;
    public final long price;
    public final String permission;
    public final int rentHours;
    public final List<StartItem> items = new ArrayList<>();
    public final List<String> abilities;
    public final Set<String> allowedModes;
    public final String model;

    KitDefinition(String id, Ruleset.Reader r) {
        this.id = id;
        ConfigurationSection s = r.section();
        enabled = r.bool("enabled", true);
        category = s.getString("category", "CLASSIC").toUpperCase(Locale.ROOT);
        icon = s.getString("icon", "CHEST");
        price = (long) r.number("price", 0, -1, 1_000_000_000);
        permission = s.getString("permission", "");
        rentHours = r.integer("rent-hours", 0, 0, 87_600);
        for (Object raw : s.getList("starting-items", List.of())) {
            if (raw instanceof Map<?, ?> map) {
                Map<String, Integer> enchantments = new LinkedHashMap<>();
                if (map.get("enchantments") instanceof Map<?, ?> levels) {
                    levels.forEach((name, level) -> enchantments.put(String.valueOf(name), level instanceof Number n ? n.intValue() : 1));
                }
                items.add(new StartItem(String.valueOf(map.get("material")), map.get("amount") instanceof Number n ? n.intValue() : 1, enchantments,
                        Boolean.TRUE.equals(map.get("unbreakable"))));
            } else {
                String[] parts = String.valueOf(raw).split(":");
                int amount = 1;
                try {
                    amount = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 1;
                } catch (NumberFormatException e) {
                    r.problem("starting-items", "'" + raw + "' has an invalid amount, using 1");
                }
                items.add(new StartItem(parts[0].trim(), Math.max(1, Math.min(64, amount)), Map.of(), false));
            }
        }
        abilities = List.copyOf(s.getStringList("abilities"));
        Set<String> modes = new java.util.HashSet<>();
        s.getStringList("allowed-modes").forEach(mode -> modes.add(mode.toLowerCase(Locale.ROOT)));
        allowedModes = Set.copyOf(modes);
        model = s.getString("model", "");
    }

    public boolean isAvailableIn(Ruleset rules) {
        if (!enabled || rules.kitExclude.contains(id)) {
            return false;
        }
        if (rules.kitInclude.contains(id)) {
            return true;
        }
        return rules.kitCategories.contains(category) && (allowedModes.isEmpty() || allowedModes.contains(rules.id));
    }

    public boolean isFree() {
        return price == 0 && permission.isBlank();
    }
}
