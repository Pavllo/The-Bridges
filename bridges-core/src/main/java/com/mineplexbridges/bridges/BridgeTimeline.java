package com.mineplexbridges.bridges;

import java.util.ArrayList;
import java.util.List;

/** Spreads the slices of one bridge over an animation, independent of how blocks are finally placed. */
public final class BridgeTimeline {

    private final List<List<Integer>> steps;
    private final int durationTicks;
    private int nextStep;

    public BridgeTimeline(BridgePattern pattern, int slices, int durationTicks, long seed) {
        this.steps = pattern.steps(slices, seed);
        this.durationTicks = Math.max(1, durationTicks);
    }

    /** Slices that became due up to the given tick and were not returned before. */
    public List<Integer> due(int tick) {
        int target = (int) Math.min(steps.size(), Math.ceil(steps.size() * (tick + 1) / (double) durationTicks));
        List<Integer> result = new ArrayList<>();
        while (nextStep < target) {
            result.addAll(steps.get(nextStep++));
        }
        return result;
    }

    public boolean finished() {
        return nextStep >= steps.size();
    }

    public double progress() {
        return steps.isEmpty() ? 1 : nextStep / (double) steps.size();
    }
}
