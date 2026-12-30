package com.mineplexbridges.api;

/** Read-only snapshot of an arena. */
public record ArenaView(String id, String mode, String map, String state, int players, int minimumPlayers, int maximumPlayers, boolean joinable) { }
