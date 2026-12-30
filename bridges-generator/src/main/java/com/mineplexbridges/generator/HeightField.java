package com.mineplexbridges.generator;

import java.util.ArrayList;
import java.util.List;

/** Surface heights of one landmass, in coordinates relative to its centre. */
public final class HeightField {

    /** A flat area that structures or spawns rely on. */
    public record Pad(String name, int x, int z, int radius, int y) { }

    private final int half;
    private final int[] heights;
    private final boolean[] land;
    private final boolean[] reserved;
    private final boolean[] path;
    private final List<Pad> pads = new ArrayList<>();

    public HeightField(int half) {
        this.half = half;
        int n = (2 * half + 1) * (2 * half + 1);
        heights = new int[n];
        land = new boolean[n];
        reserved = new boolean[n];
        path = new boolean[n];
    }

    private int index(int x, int z) {
        return (z + half) * (2 * half + 1) + x + half;
    }

    public int half() {
        return half;
    }

    public boolean inside(int x, int z) {
        return x >= -half && x <= half && z >= -half && z <= half;
    }

    public boolean isLand(int x, int z) {
        return inside(x, z) && land[index(x, z)];
    }

    public int height(int x, int z) {
        return inside(x, z) ? heights[index(x, z)] : Integer.MIN_VALUE;
    }

    void set(int x, int z, int height, boolean isLand) {
        if (inside(x, z)) {
            heights[index(x, z)] = height;
            land[index(x, z)] = isLand;
        }
    }

    public void reserve(int x, int z, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radius * radius && inside(x + dx, z + dz)) {
                    reserved[index(x + dx, z + dz)] = true;
                }
            }
        }
    }

    public boolean isReserved(int x, int z) {
        return !inside(x, z) || reserved[index(x, z)] || path[index(x, z)];
    }

    void markPath(int x, int z) {
        if (inside(x, z)) {
            path[index(x, z)] = true;
        }
    }

    public boolean isPath(int x, int z) {
        return inside(x, z) && path[index(x, z)];
    }

    public List<Pad> pads() {
        return pads;
    }

    public Pad pad(String name) {
        return pads.stream().filter(p -> p.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No slot named " + name));
    }

    public long landArea() {
        long area = 0;
        for (boolean value : land) {
            if (value) {
                area++;
            }
        }
        return area;
    }
}
