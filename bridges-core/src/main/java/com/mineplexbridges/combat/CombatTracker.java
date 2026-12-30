package com.mineplexbridges.combat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Remembers who hurt whom, so that falls, water, explosions and abilities are credited to the right player. */
public final class CombatTracker {

    public enum Cause { MELEE, PROJECTILE, ABILITY, EXPLOSION, KNOCKBACK }

    public record Hit(UUID attacker, Cause cause, double damage, long time) { }

    public record Result(UUID killer, Cause cause, List<UUID> assists) { }

    private final long windowMillis;
    private final LongSupplier clock;
    private final Map<UUID, List<Hit>> hits = new HashMap<>();

    public CombatTracker(long windowMillis, LongSupplier clock) {
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    public void record(UUID victim, UUID attacker, Cause cause, double damage) {
        if (attacker == null || victim.equals(attacker)) {
            return;
        }
        List<Hit> list = hits.computeIfAbsent(victim, k -> new ArrayList<>());
        long now = clock.getAsLong();
        list.removeIf(hit -> now - hit.time() > windowMillis);
        list.add(new Hit(attacker, cause, damage, now));
    }

    /** Whether the player was hit within the window, used for combat logging. */
    public boolean inCombat(UUID player) {
        long now = clock.getAsLong();
        return hits.getOrDefault(player, List.of()).stream().anyMatch(hit -> now - hit.time() <= windowMillis);
    }

    /** Resolves a death and forgets the victim's hits, so the same hits can never be credited twice. */
    public Result resolve(UUID victim) {
        List<Hit> list = hits.remove(victim);
        if (list == null) {
            return new Result(null, null, List.of());
        }
        long now = clock.getAsLong();
        Hit last = null;
        Map<UUID, Double> damage = new LinkedHashMap<>();
        for (Hit hit : list) {
            if (now - hit.time() <= windowMillis) {
                last = hit;
                damage.merge(hit.attacker(), hit.damage(), Double::sum);
            }
        }
        if (last == null) {
            return new Result(null, null, List.of());
        }
        damage.remove(last.attacker());
        return new Result(last.attacker(), last.cause(), List.copyOf(damage.keySet()));
    }

    public void forget(UUID player) {
        hits.remove(player);
        hits.values().forEach(list -> list.removeIf(hit -> hit.attacker().equals(player)));
    }

    public void clear() {
        hits.clear();
    }
}
