package com.mineplexbridges.cosmetics;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.config.CosmeticDefinition.Category;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;

/** Owned and selected cosmetics, and the effects they play. */
public final class CosmeticManager {

    private final ConfigManager config;
    private final PlayerProfileManager profiles;
    private final Effects effects;

    public CosmeticManager(ConfigManager config, PlayerProfileManager profiles, Effects effects) {
        this.config = config;
        this.profiles = profiles;
        this.effects = effects;
    }

    public List<CosmeticDefinition> all(Category category) {
        return config.get().cosmetics().values().stream().filter(c -> c.category() == category).toList();
    }

    public boolean owns(Player player, CosmeticDefinition cosmetic) {
        PlayerProfile profile = profiles.get(player);
        return cosmetic.price() == 0 && cosmetic.permission().isBlank() || !cosmetic.permission().isBlank() && player.hasPermission(cosmetic.permission())
                || profile != null && profile.cosmetics().contains(cosmetic.id());
    }

    private static String setting(Category category) {
        return "cosmetic." + category.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The selected and still owned cosmetic, or null. */
    public CosmeticDefinition selected(Player player, Category category) {
        PlayerProfile profile = profiles.get(player);
        CosmeticDefinition cosmetic = profile == null ? null : config.get().cosmetics().get(profile.setting(setting(category), ""));
        return cosmetic != null && cosmetic.category() == category && owns(player, cosmetic) ? cosmetic : null;
    }

    /** Selecting the current one again switches it off. Returns the new state. */
    public boolean toggle(Player player, CosmeticDefinition cosmetic) {
        PlayerProfile profile = profiles.get(player);
        if (profile == null || !owns(player, cosmetic)) {
            return false;
        }
        boolean active = cosmetic.equals(selected(player, cosmetic.category()));
        profile.putSetting(setting(cosmetic.category()), active ? "" : cosmetic.id());
        return !active;
    }

    private void play(Player owner, Category category, Location at, int count, double spread) {
        CosmeticDefinition cosmetic = selected(owner, category);
        if (cosmetic != null) {
            effects.particles(at, cosmetic.particle(), count, spread, 0.05);
            effects.soundAt(at, cosmetic.sound(), 0.8f, 1);
        }
    }

    public void kill(Player killer, Location at) {
        play(killer, Category.KILL_EFFECT, at.clone().add(0, 1, 0), 30, 0.5);
    }

    public void victory(Player winner) {
        play(winner, Category.VICTORY_EFFECT, winner.getLocation().add(0, 1.5, 0), 40, 0.8);
    }

    public void teamSelected(Player player) {
        play(player, Category.TEAM_SELECT, player.getLocation().add(0, 1, 0), 20, 0.6);
    }

    public void onBridge(Player player) {
        play(player, Category.BRIDGE_PARTICLE, player.getLocation().add(0, 0.2, 0), 2, 0.2);
    }

    public void trail(Player player) {
        play(player, Category.LOBBY_TRAIL, player.getLocation().add(0, 0.2, 0), 1, 0.15);
    }

    /** Every hazard tick for players on a finished bridge. */
    public void bridges(ArenaInstance arena, Player player) {
        Location at = player.getLocation();
        if (arena.bridgeBlocks.contains(ArenaInstance.key(at.getBlockX(), at.getBlockY() - 1, at.getBlockZ()))) {
            onBridge(player);
        }
    }
}
