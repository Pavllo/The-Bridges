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
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.function.Function;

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

    private Function<Participant, LivingEntity> botBodies = bot -> null;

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

    /** @param bodies finds the mob of a bot */
    public void connect(Function<Participant, LivingEntity> bodies) {
        botBodies = bodies;
    }

    /** Where a fighter is right now: the player, or the mob of a bot. Null while disconnected. */
    public LivingEntity body(Participant participant) {
        return participant.bot ? botBodies.apply(participant) : participant.player();
    }

    public List<Participant> targets(ArenaInstance arena) {
        return arena.alive().stream().filter(p -> body(p) != null).toList();
    }

    /** Jumps to the fighter a spectator clicked. */
    public boolean teleport(Player spectator, Entity clicked) {
        ArenaInstance arena = arenas.of(spectator);
        return arena != null && arena.alive().stream().filter(p -> clicked.equals(body(p))).findFirst().map(p -> teleport(spectator, p)).orElse(false);
    }

    public boolean teleport(Player spectator, Participant target) {
        ArenaInstance arena = arenas.of(spectator);
        LivingEntity body = body(target);
        if (arena == null || body == null || !isSpectating(spectator) || arena.participant(target.id) != target || !target.isAlive()) {
            return false;
        }
        spectator.teleport(body.getLocation().add(0, 2, 0));
        messages.actionBar(spectator, "spectator.watching", "player", target.name);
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
