package com.mineplexbridges.generator;

import java.util.EnumMap;
import java.util.Map;

/** Exact number of ore blocks and minimum number of logs each team island receives. */
public record ResourceBudget(Map<Ore, Integer> ores, int logs, double visibleShare) {

    public enum Ore {
        COAL("coal_ore", 0.35, 1.0, 10), IRON("iron_ore", 0.0, 1.0, 7), GOLD("gold_ore", 0.0, 0.55, 5),
        REDSTONE("redstone_ore", 0.0, 0.45, 6), LAPIS("lapis_ore", 0.0, 0.6, 5), DIAMOND("diamond_ore", 0.0, 0.35, 4);

        private final String block;
        private final double minDepth;
        private final double maxDepth;
        private final int veinSize;

        Ore(String block, double minDepth, double maxDepth, int veinSize) {
            this.block = block;
            this.minDepth = minDepth;
            this.maxDepth = maxDepth;
            this.veinSize = veinSize;
        }

        public String block() { return block; }

        /** Lowest relative height, 0 being the bottom of the island. */
        public double low() { return minDepth; }

        public double high() { return maxDepth; }

        public int veinSize() { return veinSize; }
    }

    public ResourceBudget {
        ores = Map.copyOf(ores);
    }

    /** Classic targets: coal 80-120, iron 100-150, gold 15-25, diamond 12-20, logs 100-160. */
    public static ResourceBudget forSize(ArenaSize size) {
        double s = size.budget();
        Map<Ore, Integer> ores = new EnumMap<>(Ore.class);
        ores.put(Ore.COAL, (int) Math.round(100 * s));
        ores.put(Ore.IRON, (int) Math.round(125 * s));
        ores.put(Ore.GOLD, (int) Math.round(20 * s));
        ores.put(Ore.REDSTONE, (int) Math.round(30 * s));
        ores.put(Ore.LAPIS, (int) Math.round(20 * s));
        ores.put(Ore.DIAMOND, (int) Math.round(16 * s));
        return new ResourceBudget(ores, (int) Math.round(130 * s), 0.45);
    }

    public ResourceBudget with(Ore ore, int amount) {
        Map<Ore, Integer> copy = new EnumMap<>(ores);
        copy.put(ore, Math.max(0, amount));
        return new ResourceBudget(copy, logs, visibleShare);
    }

    public ResourceBudget withLogs(int amount) {
        return new ResourceBudget(ores, amount, visibleShare);
    }
}
