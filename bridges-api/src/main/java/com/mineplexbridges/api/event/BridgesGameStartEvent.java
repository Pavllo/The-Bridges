package com.mineplexbridges.api.event;

import java.util.Set;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Players have been moved to their islands and the preparation phase begins. */
public final class BridgesGameStartEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String arenaId;
    private final UUID matchId;
    private final Set<UUID> players;
    private final boolean test;

    public BridgesGameStartEvent(String arenaId, UUID matchId, Set<UUID> players, boolean test) {
        this.arenaId = arenaId;
        this.matchId = matchId;
        this.players = players;
        this.test = test;
    }

    public String getArenaId() {
        return arenaId;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public Set<UUID> getPlayers() {
        return players;
    }

    public boolean isTest() {
        return test;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
