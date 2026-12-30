package com.mineplexbridges.api;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Entry point for other plugins, registered in the Bukkit ServicesManager:
 * {@code Bukkit.getServicesManager().load(BridgesApi.class)}. Call it on the main thread.
 */
public interface BridgesApi {

    Collection<ArenaView> arenas();

    Optional<ArenaView> arenaOf(UUID player);

    /** Statistics of an online player. */
    Optional<PlayerView> player(UUID player);

    /**
     * Adds or removes coins. A key can be used only once, so repeating a call with the same key is harmless.
     * Completes with the new balance, or empty if the key was used or the player cannot afford it.
     */
    CompletableFuture<Optional<Long>> changeCoins(UUID player, long amount, String reason, String key);

    boolean join(UUID player, String arenaId);

    boolean leave(UUID player);
}
