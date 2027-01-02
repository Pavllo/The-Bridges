package com.mineplexbridges.arena;

import com.mineplexbridges.player.SavedState;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One player's part in one match. Kept until the match is stored, even if the player leaves or disconnects. */
public final class Participant {

    /** ALIVE is still fighting, OUT was eliminated, GONE left the arena on purpose. */
    public enum Status { WAITING, ALIVE, OUT, GONE }

    public final UUID id;
    public final String name;
    /** Controlled by the plugin; {@link #player()} is always null. */
    public final boolean bot;
    public final long joinedAt = System.currentTimeMillis();
    private final Map<Stat, Long> stats = new EnumMap<>(Stat.class);
    /** Bridges this player already crossed, so walking back and forth counts once. */
    public final Set<String> crossed = new HashSet<>();
    public Status status = Status.WAITING;
    public int team = -1;
    public Integer chosenTeam;
    public String kit;
    public boolean kitGiven;
    public int lives;
    public Location lastSafe;
    public long protectedUntil;
    public long disconnectedAt;
    public SavedState saved;
    public long playedMillis;
    public long startedAt;
    public boolean quit;
    public long lastWaterDamage;
    public long lastWarning;
    public long lastTeleport;

    public Participant(UUID id, String name) {
        this(id, name, false);
    }

    public Participant(UUID id, String name, boolean bot) {
        this.id = id;
        this.name = name;
        this.bot = bot;
    }

    /** The player if online and still part of this arena, otherwise null. */
    public Player player() {
        return disconnectedAt > 0 || status == Status.GONE ? null : Bukkit.getPlayer(id);
    }

    public boolean isAlive() {
        return status == Status.ALIVE;
    }

    public void add(Stat stat, long amount) {
        if (amount > 0) {
            stats.merge(stat, amount, Long::sum);
        }
    }

    public long stat(Stat stat) {
        return stats.getOrDefault(stat, 0L);
    }

    public Map<Stat, Long> stats() {
        return stats;
    }

    public boolean isProtected() {
        return System.currentTimeMillis() < protectedUntil;
    }
}
