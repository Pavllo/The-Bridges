package com.mineplexbridges.player;

import com.mineplexbridges.statistics.Stat;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cached view of a stored player. Coins, experience and purchases only change after the database has committed them;
 * this class never decides a balance by itself.
 */
public final class PlayerProfile {

    private final UUID id;
    private volatile String name;
    private volatile String language;
    private volatile String selectedKit;
    private volatile long coins;
    private volatile long experience;
    private volatile long firstSeen;
    private volatile long lastSeen;
    private volatile String lastWinDay = "";
    private final Map<Stat, Long> stats = new EnumMap<>(Stat.class);
    private final Map<String, Long> kits = new ConcurrentHashMap<>();
    private final Set<String> cosmetics = ConcurrentHashMap.newKeySet();
    private final Map<String, String> settings = new ConcurrentHashMap<>();
    private final Set<String> achievements = ConcurrentHashMap.newKeySet();
    private final Map<String, QuestProgress> quests = new ConcurrentHashMap<>();
    private volatile boolean dirty;

    public record QuestProgress(String period, long progress, boolean claimed) { }

    public PlayerProfile(UUID id, String name, String language) {
        this.id = id;
        this.name = name;
        this.language = language;
    }

    public UUID id() { return id; }

    public String name() { return name; }

    public void name(String value) { name = value; dirty = true; }

    public String language() { return language; }

    public void language(String value) { language = value; dirty = true; }

    public String selectedKit() { return selectedKit; }

    public void selectedKit(String value) { selectedKit = value; dirty = true; }

    public long coins() { return coins; }

    public void coins(long value) { coins = value; }

    public long experience() { return experience; }

    public void experience(long value) { experience = value; }

    public long firstSeen() { return firstSeen; }

    public void firstSeen(long value) { firstSeen = value; }

    public long lastSeen() { return lastSeen; }

    public void lastSeen(long value) { lastSeen = value; dirty = true; }

    public String lastWinDay() { return lastWinDay; }

    public void lastWinDay(String value) { lastWinDay = value == null ? "" : value; }

    public synchronized long stat(Stat stat) { return stats.getOrDefault(stat, 0L); }

    public synchronized void stat(Stat stat, long value) { stats.put(stat, value); }

    public synchronized void add(Map<Stat, Long> delta) { delta.forEach((stat, amount) -> stats.merge(stat, amount, Long::sum)); }

    /** Kit id to expiry time in milliseconds; 0 means permanent. */
    public Map<String, Long> kits() { return kits; }

    public boolean ownsKit(String kit, long now) {
        Long until = kits.get(kit);
        return until != null && (until == 0 || until > now);
    }

    public Set<String> cosmetics() { return cosmetics; }

    public String setting(String key, String fallback) { return settings.getOrDefault(key, fallback); }

    public void putSetting(String key, String value) { settings.put(key, value); dirty = true; }

    public Map<String, String> settings() { return settings; }

    public Set<String> achievements() { return achievements; }

    public Map<String, QuestProgress> quests() { return quests; }

    /** Clears the flag and reports whether there was something to save. */
    public boolean takeDirty() {
        boolean was = dirty;
        dirty = false;
        return was;
    }

    public void markDirty() { dirty = true; }
}
