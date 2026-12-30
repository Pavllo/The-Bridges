package com.mineplexbridges.bridges;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Order in which the slices of a bridge appear. Slice 0 is at the team island. */
public enum BridgePattern {
    ISLANDS_TO_CENTER, CENTER_TO_ISLANDS, BOTH_ENDS, SEQUENTIAL, WAVE, RANDOM;

    private static final int SEGMENT = 5;

    /** Every slice exactly once, grouped into steps; slices in one step appear together. */
    public List<List<Integer>> steps(int slices, long seed) {
        List<List<Integer>> steps = new ArrayList<>();
        switch (this) {
            case ISLANDS_TO_CENTER -> {
                for (int i = 0; i < slices; i++) {
                    steps.add(List.of(i));
                }
            }
            case CENTER_TO_ISLANDS -> {
                for (int i = slices - 1; i >= 0; i--) {
                    steps.add(List.of(i));
                }
            }
            case BOTH_ENDS -> {
                for (int i = 0, j = slices - 1; i <= j; i++, j--) {
                    steps.add(i == j ? List.of(i) : List.of(i, j));
                }
            }
            case SEQUENTIAL -> {
                for (int i = 0; i < slices; i += SEGMENT) {
                    List<Integer> segment = new ArrayList<>();
                    for (int k = i; k < Math.min(slices, i + SEGMENT); k++) {
                        segment.add(k);
                    }
                    steps.add(segment);
                }
            }
            case WAVE -> {
                // Every third slice first, then the gaps: three waves running outward.
                for (int offset = 0; offset < 3; offset++) {
                    for (int i = offset; i < slices; i += 3) {
                        steps.add(List.of(i));
                    }
                }
            }
            case RANDOM -> {
                List<Integer> order = new ArrayList<>();
                for (int i = 0; i < slices; i++) {
                    order.add(i);
                }
                Collections.shuffle(order, new Random(seed));
                order.forEach(i -> steps.add(List.of(i)));
            }
            default -> throw new IllegalStateException();
        }
        return steps;
    }
}
