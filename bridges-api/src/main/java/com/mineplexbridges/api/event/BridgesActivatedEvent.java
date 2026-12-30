package com.mineplexbridges.api.event;

import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Every bridge of an arena is finished and the islands are open. */
public final class BridgesActivatedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String arenaId;
    private final UUID matchId;

    public BridgesActivatedEvent(String arenaId, UUID matchId) {
        this.arenaId = arenaId;
        this.matchId = matchId;
    }

    public String getArenaId() {
        return arenaId;
    }

    public UUID getMatchId() {
        return matchId;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
