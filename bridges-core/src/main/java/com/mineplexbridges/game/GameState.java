package com.mineplexbridges.game;

/** Phases of an arena, in the order they normally occur. */
public enum GameState {
    WAITING, STARTING, PRE_GAME, BRIDGES_ACTIVATING, BRIDGES_ACTIVE, DEATHMATCH, ENDING, RESETTING;

    /** Players are on the islands and the match is undecided. */
    public boolean isPlaying() {
        return this == PRE_GAME || this == BRIDGES_ACTIVATING || this == BRIDGES_ACTIVE || this == DEATHMATCH;
    }

    public boolean isJoinable() {
        return this == WAITING || this == STARTING;
    }

    /** The access regions are open and deaths are final. */
    public boolean isCombat() {
        return this == BRIDGES_ACTIVE || this == DEATHMATCH;
    }
}
