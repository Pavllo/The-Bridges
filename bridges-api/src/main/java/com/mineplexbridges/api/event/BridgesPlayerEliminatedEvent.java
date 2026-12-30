package com.mineplexbridges.api.event;

import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** A player is out of the match for good. The killer may be null. */
public final class BridgesPlayerEliminatedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String arenaId;
    private final UUID matchId;
    private final UUID playerId;
    private final UUID killerId;

    public BridgesPlayerEliminatedEvent(String arenaId, UUID matchId, UUID playerId, UUID killerId) {
        this.arenaId = arenaId;
        this.matchId = matchId;
        this.playerId = playerId;
        this.killerId = killerId;
    }

    public String getArenaId() {
        return arenaId;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public UUID getKillerId() {
        return killerId;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
