package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns two endpoints into a walkable bridge. Heights are planned in half blocks, so slabs smooth every slope. */
public final class BridgePlanner {

    private BridgePlanner() {
    }

    /**
     * @param from surface block at the island end
     * @param to surface block at the far end
     */
    public static BridgePlan plan(String id, int team, int[] from, int[] to, int width, BridgeStyle style, BlockVolume base) {
        StatePalette palette = base.palette();
        double dx = to[0] - from[0];
        double dz = to[2] - from[2];
        double length = Math.max(1, Math.sqrt(dx * dx + dz * dz));
        double ux = dx / length;
        double uz = dz / length;
        double half = width / 2.0;
        int steps = (int) Math.ceil(length);
        // The curve only spans the gap itself; over solid ground the deck stays level with the gate.
        int first = 0;
        while (first < steps / 2 && landed(base, from, ux, uz, first + 1, from[1])) {
            first++;
        }
        int last = steps;
        while (last > steps / 2 + 1 && landed(base, from, ux, uz, last - 1, to[1])) {
            last--;
        }
        int[] halfHeights = heights(from[1], to[1], steps, first, last, style.form());

        Map<Long, double[]> cells = new LinkedHashMap<>();
        int range = (int) Math.ceil(half) + 1;
        for (int i = 0; i <= steps; i++) {
            int cx = (int) Math.round(from[0] + ux * i);
            int cz = (int) Math.round(from[2] + uz * i);
            for (int ox = -range; ox <= range; ox++) {
                for (int oz = -range; oz <= range; oz++) {
                    int x = cx + ox;
                    int z = cz + oz;
                    double rx = x - from[0];
                    double rz = z - from[2];
                    double along = rx * ux + rz * uz;
                    double across = Math.abs(-rx * uz + rz * ux);
                    if (across < half + 0.35 && along > -0.5 && along < length + 0.5) {
                        cells.putIfAbsent(key(x, z), new double[] {x, z, along, across});
                    }
                }
            }
        }
        List<Map<Long, BridgePlan.Placed>> slices = new ArrayList<>();
        for (int i = 0; i <= steps; i++) {
            slices.add(new LinkedHashMap<>());
        }
        Set<Long> gapCells = new HashSet<>();
        for (Map.Entry<Long, double[]> entry : cells.entrySet()) {
            double[] cell = entry.getValue();
            int slice = clamp((int) Math.round(cell[2]), steps);
            int top = halfHeights[slice];
            int y = Math.floorDiv(top, 2);
            if (!solid(base, (int) cell[0], y, (int) cell[1]) && !solid(base, (int) cell[0], y - 1, (int) cell[1])) {
                gapCells.add(entry.getKey());
            }
        }
        for (Map.Entry<Long, double[]> entry : cells.entrySet()) {
            double[] cell = entry.getValue();
            int x = (int) cell[0];
            int z = (int) cell[1];
            int slice = clamp((int) Math.round(cell[2]), steps);
            int top = halfHeights[slice];
            // top / 2 is the walking surface measured in blocks above y = 0 of the surface block's top face
            int y = Math.floorDiv(top, 2);
            boolean halfStep = Math.floorMod(top, 2) == 1;
            Map<Long, BridgePlan.Placed> target = slices.get(slice);
            if (!gapCells.contains(entry.getKey())) {
                continue;
            }
            boolean edge = cell[3] > half - 0.75;
            String deck = edge ? style.edge() : style.deck();
            put(target, base, palette, x, y, z, deck);
            if (halfStep) {
                put(target, base, palette, x, y + 1, z, edge ? style.edge() : style.slab() + "[type=bottom]");
            }
            int surface = halfStep ? y + 1 : y;
            boolean post = slice % 6 == 3;
            if (edge) {
                put(target, base, palette, x, surface + 1, z, style.rail());
                if (post && !style.lamp().isEmpty()) {
                    put(target, base, palette, x, surface + 2, z, style.lamp());
                }
            }
            double t = slice / (double) steps;
            int thickness = style.form() == BridgeStyle.Form.ARCH ? (int) Math.round(3.2 * Math.pow(Math.abs(t - 0.5) * 2, 3)) : 0;
            if (style.form() == BridgeStyle.Form.HUMPS && slice % 8 == 0 || style.form() == BridgeStyle.Form.FLAT && edge && slice % 8 == 0) {
                thickness = 4;
            }
            for (int d = 1; d <= thickness; d++) {
                put(target, base, palette, x, y - d, z, style.support());
            }
        }
        List<List<BridgePlan.Placed>> ordered = new ArrayList<>();
        for (Map<Long, BridgePlan.Placed> slice : slices) {
            if (!slice.isEmpty()) {
                ordered.add(List.copyOf(slice.values()));
            }
        }
        List<int[]> path = new ArrayList<>();
        for (int i = 0; i <= steps; i += 4) {
            path.add(new int[] {(int) Math.round(from[0] + ux * i), Math.floorDiv(halfHeights[i] + 1, 2), (int) Math.round(from[2] + uz * i)});
        }
        path.add(to.clone());
        return new BridgePlan(id, team, width, from.clone(), to.clone(), path, ordered);
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    private static boolean landed(BlockVolume base, int[] from, double ux, double uz, int step, int y) {
        int x = (int) Math.round(from[0] + ux * step);
        int z = (int) Math.round(from[2] + uz * step);
        return solid(base, x, y, z) || solid(base, x, y - 1, z);
    }

    private static int[] heights(int fromY, int toY, int steps, int first, int last, BridgeStyle.Form form) {
        int span = Math.max(1, last - first);
        double rise = switch (form) {
            case ARCH -> Math.min(4, span / 7.0);
            case SAG -> -Math.min(1.5, span / 14.0);
            case HUMPS -> 1.5;
            case FLAT -> 0;
        };
        int[] result = new int[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = Math.max(0, Math.min(1, (i - first) / (double) span));
            double curve = form == BridgeStyle.Form.HUMPS ? Math.pow(Math.sin(t * Math.PI * 3), 2) : 4 * t * (1 - t);
            result[i] = (int) Math.round(2 * (fromY + (toY - fromY) * t + rise * curve));
        }
        result[0] = 2 * fromY;
        result[steps] = 2 * toY;
        for (int i = 1; i <= steps; i++) {
            result[i] = Math.max(result[i - 1] - 1, Math.min(result[i - 1] + 1, result[i]));
        }
        for (int i = steps - 1; i >= 0; i--) {
            result[i] = Math.max(result[i + 1] - 1, Math.min(result[i + 1] + 1, result[i]));
        }
        return result;
    }

    private static boolean solid(BlockVolume base, int x, int y, int z) {
        BlockState state = base.state(x, y, z);
        return switch (base.palette().registry().shape(state.name(), state.properties())) {
            case SOLID, TALL, LOW -> !state.name().endsWith("_leaves");
            default -> false;
        };
    }

    private static void put(Map<Long, BridgePlan.Placed> target, BlockVolume base, StatePalette palette, int x, int y, int z, String state) {
        if (!solid(base, x, y, z)) {
            target.put(key(x, z) * 512 + y, new BridgePlan.Placed(x, y, z, palette.state(palette.id(state))));
        }
    }

    private static long key(int x, int z) {
        return (long) (x + 4096) << 13 | z + 4096;
    }

    /** Rotates a plan around the map centre for another team. */
    static BridgePlan rotate(BridgePlan plan, String id, int team, int turns) {
        List<List<BridgePlan.Placed>> slices = new ArrayList<>();
        Map<BlockState, BlockState> cache = new HashMap<>();
        for (List<BridgePlan.Placed> slice : plan.slices()) {
            List<BridgePlan.Placed> copy = new ArrayList<>(slice.size());
            for (BridgePlan.Placed placed : slice) {
                int[] p = turn(placed.x(), placed.y(), placed.z(), turns);
                copy.add(new BridgePlan.Placed(p[0], p[1], p[2], cache.computeIfAbsent(placed.state(), s -> s.rotate(turns))));
            }
            slices.add(copy);
        }
        List<int[]> path = new ArrayList<>();
        for (int[] point : plan.path()) {
            path.add(turn(point[0], point[1], point[2], turns));
        }
        int[] s = plan.start();
        int[] e = plan.end();
        return new BridgePlan(id, team, plan.width(), turn(s[0], s[1], s[2], turns), turn(e[0], e[1], e[2], turns), path, slices);
    }

    static int[] turn(int x, int y, int z, int turns) {
        for (int i = 0; i < turns; i++) {
            int nx = -z;
            z = x;
            x = nx;
        }
        return new int[] {x, y, z};
    }
}
