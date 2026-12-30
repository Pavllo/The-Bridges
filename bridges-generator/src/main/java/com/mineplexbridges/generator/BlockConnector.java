package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;

import java.util.ArrayDeque;

/**
 * Resolves the states vanilla would compute from neighbours: fence, wall, pane and bar connections, stair corners
 * and leaf distances. Structures are placed without physics, so this has to happen during generation.
 */
public final class BlockConnector {

    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final String[] NAMES = {"north", "east", "south", "west"};

    private BlockConnector() {
    }

    public static void connect(BlockVolume volume) {
        StatePalette palette = volume.palette();
        BlockRegistry registry = palette.registry();
        int known = palette.size();
        byte[] kind = new byte[known];
        boolean[] cube = new boolean[known];
        for (int i = 0; i < known; i++) {
            String name = palette.state(i).name();
            cube[i] = registry.isFullCube(name);
            kind[i] = (byte) (name.endsWith("_fence") ? 1 : name.endsWith("_wall") ? 2 : name.endsWith("_pane") || name.endsWith("_bars") ? 3
                    : name.endsWith("_stairs") ? 4 : 0);
        }
        volume.forEach((x, y, z, id) -> {
            if (id >= known || kind[id] == 0) {
                return;
            }
            BlockState state = palette.state(id);
            if (kind[id] == 4) {
                volume.set(x, y, z, palette.id(state.with("shape", stairShape(volume, state, x, y, z))));
                return;
            }
            int count = 0;
            boolean[] linked = new boolean[4];
            for (int s = 0; s < 4; s++) {
                int other = volume.get(x + SIDES[s][0], y, z + SIDES[s][1]);
                BlockState neighbour = palette.state(other);
                byte otherKind = other < known ? kind[other] : kindOf(neighbour.name());
                boolean solid = other < known ? cube[other] : registry.isFullCube(neighbour.name());
                boolean stairBack = otherKind == 4 && NAMES[(s + 2) % 4].equals(neighbour.get("facing"));
                linked[s] = solid || stairBack || otherKind == kind[id] || kind[id] >= 2 && otherKind >= 2 && otherKind <= 3;
                count += linked[s] ? 1 : 0;
            }
            BlockState result = state;
            for (int s = 0; s < 4; s++) {
                result = result.with(NAMES[s], kind[id] == 2 ? (linked[s] ? "low" : "none") : Boolean.toString(linked[s]));
            }
            if (kind[id] == 2) {
                boolean straight = count == 2 && (linked[0] && linked[2] || linked[1] && linked[3]);
                result = result.with("up", Boolean.toString(!straight || volume.get(x, y + 1, z) != 0));
            }
            volume.set(x, y, z, palette.id(result));
        });
        leaves(volume);
    }

    private static byte kindOf(String name) {
        return (byte) (name.endsWith("_fence") ? 1 : name.endsWith("_wall") ? 2 : name.endsWith("_pane") || name.endsWith("_bars") ? 3
                : name.endsWith("_stairs") ? 4 : 0);
    }

    private static int side(String facing) {
        for (int i = 0; i < 4; i++) {
            if (NAMES[i].equals(facing)) {
                return i;
            }
        }
        throw new IllegalArgumentException(facing);
    }

    private static String stairShape(BlockVolume volume, BlockState state, int x, int y, int z) {
        int facing = side(state.get("facing"));
        BlockState front = volume.state(x + SIDES[facing][0], y, z + SIDES[facing][1]);
        if (isStair(front, state.get("half"))) {
            int other = side(front.get("facing"));
            if (other % 2 != facing % 2 && differs(volume, state, x, y, z, (other + 2) % 4)) {
                return other == (facing + 3) % 4 ? "outer_left" : "outer_right";
            }
        }
        BlockState back = volume.state(x - SIDES[facing][0], y, z - SIDES[facing][1]);
        if (isStair(back, state.get("half"))) {
            int other = side(back.get("facing"));
            if (other % 2 != facing % 2 && differs(volume, state, x, y, z, other)) {
                return other == (facing + 3) % 4 ? "inner_left" : "inner_right";
            }
        }
        return "straight";
    }

    private static boolean isStair(BlockState state, String half) {
        return state.name().endsWith("_stairs") && state.get("half").equals(half);
    }

    private static boolean differs(BlockVolume volume, BlockState state, int x, int y, int z, int side) {
        BlockState other = volume.state(x + SIDES[side][0], y, z + SIDES[side][1]);
        return !isStair(other, state.get("half")) || !other.get("facing").equals(state.get("facing"));
    }

    /** Leaves within six blocks of a log decay naturally once players cut the tree; the rest are decoration and persist. */
    private static void leaves(BlockVolume volume) {
        StatePalette palette = volume.palette();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        java.util.Map<Long, Integer> distance = new java.util.HashMap<>();
        volume.forEach((x, y, z, id) -> {
            String name = palette.state(id).name();
            if (name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_stem")) {
                queue.add(new int[] {x, y, z, 0});
            }
        });
        int[][] directions = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            if (p[3] >= 6) {
                continue;
            }
            for (int[] d : directions) {
                int x = p[0] + d[0];
                int y = p[1] + d[1];
                int z = p[2] + d[2];
                if (!palette.state(volume.get(x, y, z)).name().endsWith("_leaves")) {
                    continue;
                }
                long key = ((long) (x + 4096) << 26) | ((long) (z + 4096) << 12) | (y + 512);
                if (distance.putIfAbsent(key, p[3] + 1) == null) {
                    queue.add(new int[] {x, y, z, p[3] + 1});
                }
            }
        }
        volume.forEach((x, y, z, id) -> {
            BlockState state = palette.state(id);
            if (state.name().endsWith("_leaves")) {
                long key = ((long) (x + 4096) << 26) | ((long) (z + 4096) << 12) | (y + 512);
                Integer d = distance.get(key);
                volume.set(x, y, z, palette.id(d == null ? state.with("persistent", "true") : state.with("distance", Integer.toString(d)).with("persistent", "false")));
            }
        });
    }
}
