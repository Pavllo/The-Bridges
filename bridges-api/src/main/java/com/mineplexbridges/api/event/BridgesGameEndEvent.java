package com.mineplexbridges.api.event;

import java.util.List;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** A match has been decided. The winning team is -1 for a draw. */
public final class BridgesGameEndEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String arenaId;
    private final UUID matchId;
    private final int winningTeam;
    private final List<UUID> winners;
    private final boolean test;

    public BridgesGameEndEvent(String arenaId, UUID matchId, int winningTeam, List<UUID> winners, boolean test) {
        this.arenaId = arenaId;
        this.matchId = matchId;
        this.winningTeam = winningTeam;
        this.winners = winners;
        this.test = test;
    }

    public String getArenaId() {
        return arenaId;
    }

    public UUID getMatchId() {
        return matchId;
    }

    public int getWinningTeam() {
        return winningTeam;
    }

    public List<UUID> getWinners() {
        return winners;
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
