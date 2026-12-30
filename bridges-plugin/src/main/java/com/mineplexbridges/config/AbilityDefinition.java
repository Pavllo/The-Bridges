package com.mineplexbridges.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** One entry of abilities.yml. */
public final class AbilityDefinition {

    public enum Trigger { RIGHT_CLICK, SNEAK_RIGHT_CLICK, LEFT_CLICK, PROJECTILE_HIT, KILL, BLOCK_BREAK, DAMAGE_RECEIVED, PASSIVE, START;

        /** Started by the player on purpose, so it needs an item, feedback and a cooldown display. */
        public boolean isActive() {
            return this == RIGHT_CLICK || this == SNEAK_RIGHT_CLICK || this == LEFT_CLICK;
        }
    }

    public final String id;
    public final String type;
    public final Trigger trigger;
    public final double cooldown;
    public final int charges;
    public final int interval;
    public final Set<String> states;
    public final String item;
    public final String costMaterial;
    public final int costAmount;
    public final String sound;
    public final String particle;
    public final boolean givesItem;
    public final ConfigurationSection params;

    AbilityDefinition(String id, Ruleset.Reader r) {
        this.id = id;
        ConfigurationSection s = r.section();
        type = s.getString("type", "").toLowerCase(Locale.ROOT);
        trigger = r.oneOf("trigger", Trigger.class, Trigger.RIGHT_CLICK);
        cooldown = r.number("cooldown", 0, 0, 3600);
        charges = r.integer("charges", 1, 1, 20);
        interval = r.integer("interval", 5, 1, 3600);
        Set<String> set = new HashSet<>();
        List<String> configured = s.getStringList("states");
        for (String state : configured) {
            if (List.of("preparation", "bridges", "combat").contains(state)) {
                set.add(state);
            } else {
                r.problem("states", "unknown state '" + state + "'");
            }
        }
        states = Set.copyOf(set);
        item = s.getString("item", "");
        costMaterial = s.getString("cost.material", "");
        costAmount = r.integer("cost.amount", 0, 0, 64);
        givesItem = r.bool("gives-item", costMaterial.isBlank()) && trigger.isActive() && !item.isBlank() && !item.startsWith("*");
        sound = s.getString("sound", "");
        particle = s.getString("particle", "");
        params = s.isConfigurationSection("params") ? s.getConfigurationSection("params") : s.createSection("params");
    }
}
