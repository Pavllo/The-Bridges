package com.mineplexbridges.matchmaking;

import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/** Picks the best arena for a group: right mode, enough room, closest to starting, then closest in skill if enabled. */
public final class ArenaSelector {

    private final boolean skillMatching;

    public ArenaSelector(boolean skillMatching) {
        this.skillMatching = skillMatching;
    }

    public Optional<ArenaCandidate> select(Collection<ArenaCandidate> arenas, String mode, int groupSize, double skill) {
        Comparator<ArenaCandidate> order = Comparator.comparingInt(ArenaSelector::missing);
        order = order.thenComparingInt(a -> -a.players());
        if (skillMatching) {
            Comparator<ArenaCandidate> bySkill = Comparator.comparingDouble(a -> a.players() == 0 ? 0.5 : Math.abs(a.averageSkill() - skill));
            order = Comparator.comparing((ArenaCandidate a) -> a.players() == 0).thenComparing(bySkill).thenComparing(order);
        }
        return arenas.stream()
                .filter(ArenaCandidate::joinable)
                .filter(a -> mode == null || a.mode().equalsIgnoreCase(mode))
                .filter(a -> a.free() >= groupSize)
                .min(order.thenComparing(ArenaCandidate::id));
    }

    private static int missing(ArenaCandidate arena) {
        return Math.max(0, arena.minimum() - arena.players());
    }
}
