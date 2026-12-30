package com.mineplexbridges.spectator;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.lobby.HotbarService;
import com.mineplexbridges.platform.AttributeResolver;
import com.mineplexbridges.player.SavedState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Puts players into a harmless flying state. Adventure mode with flight and invisibility is used instead of the vanilla
 * spectator mode, so spectators cannot fly through walls or open containers, and still have a menu in their hotbar.
 */
public final class SpectatorManager {

    private final Plugin plugin;
    private final ArenaManager arenas;
    private final MessageService messages;
    private final AttributeResolver attributes;
    private final HotbarService hotbar;

    public SpectatorManager(Plugin plugin, ArenaManager arenas, MessageService messages, AttributeResolver attributes, HotbarService hotbar) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.messages = messages;
        this.attributes = attributes;
        this.hotbar = hotbar;
    }

    public boolean isSpectating(Player player) {
        ArenaInstance arena = arenas.of(player);
        if (arena == null) {
            return false;
        }
        Participant participant = arena.participant(player.getUniqueId());
        return arena.spectators().contains(player.getUniqueId()) || participant != null && participant.status == Participant.Status.OUT;
    }

    public void start(Player player, ArenaInstance arena, Location at) {
        SavedState.reset(player, GameMode.ADVENTURE, attributes);
        Location target = at != null && at.getWorld() == arena.stage().world() && at.getY() > arena.meta().minY ? at : arena.stage().at(arena.meta().spectator);
        player.teleport(target);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setInvisible(true);
        player.setCollidable(false);
        player.setInvulnerable(true);
        for (Player other : arena.audience()) {
            if (!isSpectating(other)) {
                other.hidePlayer(plugin, player);
            }
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other != player && isSpectating(other) && arenas.of(other) == arena) {
                player.showPlayer(plugin, other);
                other.showPlayer(plugin, player);
            }
        }
        hotbar.spectator(player);
        messages.send(player, "spectator.start");
    }

    /** Undoes everything {@link #start} changed. */
    public void stop(Player player) {
        player.setInvulnerable(false);
        player.setInvisible(false);
        player.setCollidable(true);
        for (Player other : Bukkit.getOnlinePlayers()) {
            other.showPlayer(plugin, player);
        }
    }

    /** Spectators who are already hidden must also be hidden from someone who enters later. */
    public void hideFrom(Player viewer, ArenaInstance arena) {
        for (Player other : arena.audience()) {
            if (other != viewer && isSpectating(other)) {
                viewer.hidePlayer(plugin, other);
            }
        }
    }

    public List<Player> targets(ArenaInstance arena) {
        return arena.alive().stream().map(Participant::player).filter(java.util.Objects::nonNull).toList();
    }

    public boolean teleport(Player spectator, Player target) {
        ArenaInstance arena = arenas.of(spectator);
        if (arena == null || !isSpectating(spectator) || arenas.of(target) != arena || arenas.fighter(target) == null) {
            return false;
        }
        spectator.teleport(target.getLocation().add(0, 2, 0));
        messages.actionBar(spectator, "spectator.watching", "player", target.getName());
        return true;
    }

    public void keepInside(ArenaInstance arena) {
        for (Player player : arena.audience()) {
            if (isSpectating(player) && (player.getWorld() != arena.stage().world() || !arena.isHere(player.getLocation()))) {
                player.teleport(arena.stage().at(arena.meta().spectator));
            }
        }
    }
}
