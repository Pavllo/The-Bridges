package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockState;

import java.util.List;

/** One bridge as ordered slices; slice 0 touches the team island. */
public record BridgePlan(String id, int team, int width, int[] start, int[] end, List<int[]> path, List<List<Placed>> slices) {

    public record Placed(int x, int y, int z, BlockState state) { }

    public int blockCount() {
        return slices.stream().mapToInt(List::size).sum();
    }

    public double length() {
        double length = 0;
        for (int i = 1; i < path.size(); i++) {
            int[] a = path.get(i - 1);
            int[] b = path.get(i);
            length += Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[2] - b[2], 2));
        }
        return length;
    }
}
