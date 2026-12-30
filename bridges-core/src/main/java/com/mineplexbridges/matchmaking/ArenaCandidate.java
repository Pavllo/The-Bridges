package com.mineplexbridges.matchmaking;

/** What matchmaking needs to know about an arena. */
public record ArenaCandidate(String id, String mode, int players, int minimum, int capacity, boolean joinable, double averageSkill) {

    public int free() {
        return capacity - players;
    }
}
