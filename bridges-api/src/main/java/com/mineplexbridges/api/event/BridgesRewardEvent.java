package com.mineplexbridges.api.event;

import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Match rewards have been stored in the database for a player. */
public final class BridgesRewardEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final UUID matchId;
    private final long coins;
    private final long experience;

    public BridgesRewardEvent(UUID playerId, UUID matchId, long coins, long experience) {
        this.playerId = playerId;
        this.matchId = matchId;
        this.coins = coins;
        this.experience = experience;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public long getCoins() {
        return coins;
    }

    public long getExperience() {
        return experience;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
