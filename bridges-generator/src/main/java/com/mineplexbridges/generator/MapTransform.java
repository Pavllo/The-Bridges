package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;

import java.util.ArrayList;
import java.util.List;

/** Turns a map in quarter turns around the origin and moves it. Blocks, bridges and all gameplay data stay consistent. */
public final class MapTransform {

    private MapTransform() {
    }

    private static int[] position(int[] p, int turns, int dx, int dy, int dz) {
        int[] t = BridgePlanner.turn(p[0], p[1], p[2], turns);
        return new int[] {t[0] + dx, t[1] + dy, t[2] + dz};
    }

    public static ArenaMap apply(ArenaMap map, int quarterTurns, int dx, int dy, int dz) {
        int turns = Math.floorMod(quarterTurns, 4);
        BlockVolume from = map.blocks();
        StatePalette palette = from.palette();
        int[] a = position(new int[] {from.minX(), from.minY(), from.minZ()}, turns, dx, dy, dz);
        int[] b = position(new int[] {from.maxX(), from.maxY(), from.maxZ()}, turns, dx, dy, dz);
        BlockVolume to = new BlockVolume(palette, Math.min(a[0], b[0]), a[1], Math.min(a[2], b[2]), Math.max(a[0], b[0]), b[1], Math.max(a[2], b[2]));
        from.forEach((x, y, z, id) -> {
            int[] p = position(new int[] {x, y, z}, turns, dx, dy, dz);
            to.set(p[0], p[1], p[2], palette.rotate(id, turns));
        });
        List<BridgePlan> bridges = new ArrayList<>();
        for (BridgePlan bridge : map.bridges()) {
            List<List<BridgePlan.Placed>> slices = new ArrayList<>();
            for (List<BridgePlan.Placed> slice : bridge.slices()) {
                slices.add(slice.stream().map(p -> {
                    int[] t = position(new int[] {p.x(), p.y(), p.z()}, turns, dx, dy, dz);
                    return new BridgePlan.Placed(t[0], t[1], t[2], p.state().rotate(turns));
                }).toList());
            }
            bridges.add(new BridgePlan(bridge.id(), bridge.team(), bridge.width(), position(bridge.start(), turns, dx, dy, dz),
                    position(bridge.end(), turns, dx, dy, dz), bridge.path().stream().map(p -> position(p, turns, dx, dy, dz)).toList(), slices));
        }
        List<int[]> checkpoints = map.checkpoints().stream().map(c -> {
            int[] p = position(c, turns, dx, dy, dz);
            return new int[] {p[0], p[1], p[2], c[3], c[4]};
        }).toList();
        return new ArenaMap(metadata(map.metadata(), turns, dx, dy, dz), to, bridges, checkpoints, map.generationMillis());
    }

    private static MapMetadata.Point point(MapMetadata.Point p, int turns, int dx, int dy, int dz) {
        if (p == null) {
            return null;
        }
        double[] t = rotate(p.x() - 0.5, p.z() - 0.5, turns);
        return new MapMetadata.Point(t[0] + 0.5 + dx, p.y() + dy, t[1] + 0.5 + dz, p.yaw() + 90 * turns);
    }

    private static double[] rotate(double x, double z, int turns) {
        double[] result = {x, z};
        for (int i = 0; i < turns; i++) {
            result = new double[] {-result[1], result[0]};
        }
        return result;
    }

    private static MapMetadata.Region region(MapMetadata.Region r, int turns, int dx, int dy, int dz) {
        if (r == null) {
            return null;
        }
        if (r.radius() > 0) {
            double[] c = rotate(r.centerX() - 0.5, r.centerZ() - 0.5, turns);
            return MapMetadata.Region.cylinder(r.id(), r.team(), c[0] + 0.5 + dx, c[1] + 0.5 + dz, r.radius(), r.minY() + dy, r.maxY() + dy);
        }
        int[] a = position(new int[] {r.minX(), r.minY(), r.minZ()}, turns, dx, dy, dz);
        int[] b = position(new int[] {r.maxX(), r.maxY(), r.maxZ()}, turns, dx, dy, dz);
        return MapMetadata.Region.cuboid(r.id(), r.team(), a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    private static MapMetadata metadata(MapMetadata from, int turns, int dx, int dy, int dz) {
        MapMetadata to = MapMetadata.fromMap(from.toMap());
        to.minY += dy;
        to.voidY += dy;
        to.waterY += dy;
        to.spectator = point(from.spectator, turns, dx, dy, dz);
        to.waiting = point(from.waiting, turns, dx, dy, dz);
        to.bounds = region(from.bounds, turns, dx, dy, dz);
        to.centralIsland = region(from.centralIsland, turns, dx, dy, dz);
        to.teamSpawns.replaceAll((team, points) -> points.stream().map(p -> point(p, turns, dx, dy, dz)).toList());
        to.teamIslands.replaceAll(r -> region(r, turns, dx, dy, dz));
        to.protectedRegions.replaceAll(r -> region(r, turns, dx, dy, dz));
        to.safeWater.replaceAll(r -> region(r, turns, dx, dy, dz));
        to.points.replaceAll((name, p) -> point(p, turns, dx, dy, dz));
        to.bridges.replaceAll(b -> new MapMetadata.Bridge(b.id(), b.team(), b.width(), position(b.start(), turns, dx, dy, dz), position(b.end(), turns, dx, dy, dz),
                b.path().stream().map(p -> position(p, turns, dx, dy, dz)).toList(), b.materials(), b.blocks(), b.length()));
        to.loot.replaceAll(l -> {
            int[] p = position(new int[] {l.x(), l.y(), l.z()}, turns, dx, dy, dz);
            return new MapMetadata.Loot(p[0], p[1], p[2], l.tier());
        });
        to.animals.replaceAll(animal -> {
            double[] p = rotate(animal.x() - 0.5, animal.z() - 0.5, turns);
            return new MapMetadata.Animal(animal.type(), p[0] + 0.5 + dx, animal.y() + dy, p[1] + 0.5 + dz);
        });
        return to;
    }
}
