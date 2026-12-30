package com.mineplexbridges.api;

/** Read-only snapshot of a player's progress. */
public record PlayerView(String name, long coins, long experience, int level, long wins, long losses, long kills, long deaths, String selectedKit) { }
