package com.mineplexbridges.storage;

import com.mineplexbridges.statistics.Stat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything one finished match writes to the database. */
public record MatchRecord(UUID matchId, String arena, String map, String mode, long startedAt, long endedAt, int winnerTeam,
                          List<Participant> participants, List<Event> events) {

    public record Participant(UUID player, int team, String kit, boolean won, int kills, int deaths, int assists, long secondsPlayed, Map<Stat, Long> stats) { }

    public record Event(String type, UUID actor, UUID target, int seconds) { }

    /** Outcome for one player after the transaction. */
    public record Payout(long coins, long experience, long newCoins, long newExperience, boolean firstWin) { }
}
