package com.mineplexbridges.abilities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Cooldowns for all players in one place. A single shared task polls {@link #drainReady()}; there is no task per ability. */
public final class CooldownManager {

    public record Key(UUID player, String ability) { }

    private final LongSupplier clock;
    private final Map<Key, Long> until = new HashMap<>();

    public CooldownManager(LongSupplier clock) {
        this.clock = clock;
    }

    /** Starts the cooldown if the ability is ready and reports whether it was. */
    public boolean tryUse(UUID player, String ability, long millis) {
        if (remaining(player, ability) > 0) {
            return false;
        }
        until.put(new Key(player, ability), clock.getAsLong() + Math.max(0, millis));
        return true;
    }

    public long remaining(UUID player, String ability) {
        Long end = until.get(new Key(player, ability));
        return end == null ? 0 : Math.max(0, end - clock.getAsLong());
    }

    public static int seconds(long millis) {
        return (int) ((millis + 999) / 1000);
    }

    /** Removes and returns every cooldown that ended since the last call. */
    public List<Key> drainReady() {
        long now = clock.getAsLong();
        List<Key> ready = new ArrayList<>();
        for (Iterator<Map.Entry<Key, Long>> it = until.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Key, Long> entry = it.next();
            if (entry.getValue() <= now) {
                ready.add(entry.getKey());
                it.remove();
            }
        }
        return ready;
    }

    public void clear(UUID player) {
        until.keySet().removeIf(key -> key.player().equals(player));
    }

    public void reset(UUID player, String ability) {
        until.remove(new Key(player, ability));
    }

    public int size() {
        return until.size();
    }
}
