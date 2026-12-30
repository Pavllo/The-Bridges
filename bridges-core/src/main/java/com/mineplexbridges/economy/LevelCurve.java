package com.mineplexbridges.economy;

/** Experience needed per level: base + step * (level - 1). */
public record LevelCurve(int base, int step, int maxLevel) {

    public LevelCurve {
        if (base < 1 || step < 0 || maxLevel < 1) {
            throw new IllegalArgumentException("Invalid level curve");
        }
    }

    public int level(long xp) {
        int level = 1;
        long left = Math.max(0, xp);
        while (level < maxLevel && left >= cost(level)) {
            left -= cost(level);
            level++;
        }
        return level;
    }

    public long cost(int level) {
        return base + (long) step * (level - 1);
    }

    /** Progress inside the current level, 0 to 1. */
    public double progress(long xp) {
        int level = 1;
        long left = Math.max(0, xp);
        while (level < maxLevel && left >= cost(level)) {
            left -= cost(level);
            level++;
        }
        return level >= maxLevel ? 1 : left / (double) cost(level);
    }
}
