package com.mineplexbridges.bots;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.generator.MapMetadata;
import org.bukkit.Location;

import java.util.List;

/** Breaks a long way between islands into short steps along the bridges, because mobs only find short paths. */
final class BotNavigator {

    private static final int STEP = 8;

    private BotNavigator() { }

    static Location next(ArenaInstance arena, Location from, Location goal) {
        int here = arena.islandAt(from.getX(), from.getY(), from.getZ());
        int there = arena.islandAt(goal.getX(), goal.getY(), goal.getZ());
        if (here >= 0 && here == there) {
            return goal;
        }
        if (here >= 0) {
            MapMetadata.Bridge bridge = bridge(arena, here);
            return bridge == null ? goal : along(arena, bridge, from, true, goal);
        }
        for (MapMetadata.Bridge bridge : arena.meta().bridges) {
            int index = nearest(bridge.path(), from);
            if (!bridge.path().isEmpty() && distance(bridge.path().get(index), from) <= bridge.width() + 2) {
                if (bridge.team() == there) {
                    return along(arena, bridge, from, false, goal);
                }
                if (index < bridge.path().size() - 3) {
                    return along(arena, bridge, from, true, goal);
                }
            }
        }
        MapMetadata.Bridge target = there < 0 ? null : bridge(arena, there);
        return target == null ? goal : at(arena, target.path().get(target.path().size() - 1));
    }

    private static MapMetadata.Bridge bridge(ArenaInstance arena, int team) {
        List<MapMetadata.Bridge> own = arena.meta().bridges.stream().filter(b -> b.team() == team && !b.path().isEmpty()).toList();
        return own.stream().filter(b -> {
            int[] end = b.path().get(b.path().size() - 1);
            return arena.inCenter(end[0] + 0.5, end[1], end[2] + 0.5);
        }).findFirst().orElse(own.isEmpty() ? null : own.get(0));
    }

    private static Location along(ArenaInstance arena, MapMetadata.Bridge bridge, Location from, boolean forward, Location goal) {
        List<int[]> path = bridge.path();
        int index = nearest(path, from);
        if (distance(path.get(index), from) > 5) {
            return at(arena, path.get(index));
        }
        if (forward ? index >= path.size() - 2 : index <= 1) {
            return goal;
        }
        return at(arena, path.get(Math.max(0, Math.min(path.size() - 1, index + (forward ? STEP : -STEP)))));
    }

    private static int nearest(List<int[]> path, Location from) {
        int best = 0;
        for (int i = 1; i < path.size(); i++) {
            if (distance(path.get(i), from) < distance(path.get(best), from)) {
                best = i;
            }
        }
        return best;
    }

    private static double distance(int[] point, Location at) {
        return Math.hypot(point[0] + 0.5 - at.getX(), point[2] + 0.5 - at.getZ());
    }

    private static Location at(ArenaInstance arena, int[] point) {
        return new Location(arena.stage().world(), point[0] + 0.5, point[1] + 1, point[2] + 0.5);
    }
}
