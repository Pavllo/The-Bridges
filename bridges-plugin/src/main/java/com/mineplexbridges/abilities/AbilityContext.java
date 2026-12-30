package com.mineplexbridges.abilities;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.AbilityDefinition;
import org.bukkit.entity.Player;

/**
 * One use of an ability.
 *
 * @param target the other player involved, for PROJECTILE_HIT, KILL and DAMAGE_RECEIVED, otherwise null
 */
public record AbilityContext(Player player, Participant participant, ArenaInstance arena, AbilityDefinition ability, Player target) {

    public double number(String key, double fallback) {
        return ability.params.getDouble(key, fallback);
    }

    public int integer(String key, int fallback) {
        return ability.params.getInt(key, fallback);
    }
}
