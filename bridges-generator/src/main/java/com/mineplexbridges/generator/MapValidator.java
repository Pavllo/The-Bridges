package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;

import java.util.BitSet;
import java.util.Map;

/** Checks that a generated arena can actually be played. Reachability uses a flood fill over walkable positions. */
public final class MapValidator {

    private static final int MAX_ANIMALS = 80;

    public void validate(ArenaMap map) {
        MapMetadata meta = map.metadata();
        meta.errors.clear();
        meta.warnings.clear();
        BlockVolume blocks = map.blocks();
        checkMetadata(meta);
        if (blocks.minY() < -64 || blocks.maxY() > 319) {
            meta.errors.add("Blocks exceed the world height limits");
        }
        Walker closed = new Walker(blocks);
        Walker open = new Walker(map.withBridges());
        checkSpawns(meta, blocks, closed);
        if (!isCustom(meta)) {
            checkBalance(meta);
        }

        for (int team = 0; team < meta.teamCount; team++) {
            BitSet reached = closed.flood(meta.teamSpawns.get(team).get(0));
            for (int[] checkpoint : map.checkpoints()) {
                if (checkpoint[3] == team && !closed.near(reached, checkpoint[0], checkpoint[1], checkpoint[2], 3)) {
                    (checkpoint[4] == 1 ? meta.warnings : meta.errors).add("Team " + team + " cannot walk to " + checkpoint[0] + "," + checkpoint[1] + "," + checkpoint[2]);
                }
            }
            for (int other = 0; other < meta.teamCount; other++) {
                MapMetadata.Point spawn = meta.teamSpawns.get(other).get(0);
                if (other != team && closed.near(reached, (int) Math.floor(spawn.x()), (int) spawn.y(), (int) Math.floor(spawn.z()), 1)) {
                    meta.errors.add("Islands " + team + " and " + other + " are connected before the bridges open");
                }
            }
            for (MapMetadata.Bridge bridge : meta.bridges) {
                int[] end = bridge.end();
                if (bridge.team() == team && closed.near(reached, end[0], end[1] + 1, end[2], 1)) {
                    meta.errors.add("Team " + team + " can reach the far end of " + bridge.id() + " without a bridge");
                }
            }
        }
        BitSet all = open.flood(meta.teamSpawns.get(0).get(0));
        for (int team = 1; team < meta.teamCount; team++) {
            MapMetadata.Point spawn = meta.teamSpawns.get(team).get(0);
            if (!open.near(all, (int) Math.floor(spawn.x()), (int) spawn.y(), (int) Math.floor(spawn.z()), 1)) {
                meta.errors.add("Team " + team + " is not reachable after the bridges open");
            }
        }
        for (MapMetadata.Loot loot : meta.loot) {
            if (!blocks.state(loot.x(), loot.y(), loot.z()).name().equals("chest")) {
                meta.errors.add("Loot position " + loot.x() + "," + loot.y() + "," + loot.z() + " has no chest");
            } else if (!open.near(all, loot.x(), loot.y(), loot.z(), 2)) {
                meta.errors.add("Loot chest " + loot.x() + "," + loot.y() + "," + loot.z() + " cannot be reached");
            }
        }
        for (MapMetadata.Bridge bridge : meta.bridges) {
            if (bridge.blocks() == 0) {
                meta.errors.add("Bridge " + bridge.id() + " has no blocks");
            }
            if (bridge.length() > 95) {
                meta.warnings.add("Bridge " + bridge.id() + " is " + Math.round(bridge.length()) + " blocks long");
            }
        }
        if (!closed.free((int) Math.floor(meta.spectator.x()), (int) meta.spectator.y(), (int) Math.floor(meta.spectator.z()))) {
            meta.errors.add("Spectator spawn is inside a block");
        }
        if (!closed.standable((int) Math.floor(meta.waiting.x()), (int) meta.waiting.y(), (int) Math.floor(meta.waiting.z()))) {
            meta.errors.add("Waiting lobby spawn is not safe");
        }
        if (meta.animals.size() > MAX_ANIMALS) {
            meta.errors.add("Too many animals: " + meta.animals.size());
        }
        meta.validated = meta.errors.isEmpty();
    }

    /** Built by hand and recorded with the arena commands, so there is no ore budget to compare with. */
    private static boolean isCustom(MapMetadata meta) {
        return "CUSTOM".equals(meta.category);
    }

    /** Lobbies need a safe spawn from which every interaction point can be reached on foot. */
    public void validateLobby(ArenaMap map) {
        MapMetadata meta = map.metadata();
        meta.errors.clear();
        Walker walker = new Walker(map.blocks());
        MapMetadata.Point spawn = meta.waiting;
        if (!walker.standable((int) Math.floor(spawn.x()), (int) spawn.y(), (int) Math.floor(spawn.z()))) {
            meta.errors.add("Lobby spawn is not safe");
        }
        BitSet reached = walker.flood(spawn);
        meta.points.forEach((name, point) -> {
            int x = (int) Math.floor(point.x());
            int y = (int) point.y();
            int z = (int) Math.floor(point.z());
            if (!walker.standable(x, y, z)) {
                meta.errors.add("Point " + name + " at " + x + "," + y + "," + z + " is not on solid ground");
            } else if (!walker.near(reached, x, y, z, 1)) {
                meta.errors.add("Point " + name + " at " + x + "," + y + "," + z + " cannot be reached without parkour");
            }
        });
        meta.validated = meta.errors.isEmpty();
    }

    private static void checkMetadata(MapMetadata meta) {
        if (meta.teamSpawns.size() != meta.teamCount || meta.teamIslands.size() != meta.teamCount) {
            meta.errors.add("Metadata is missing team spawns or islands");
        }
        if (meta.centralIsland == null || meta.bounds == null || meta.bridges.isEmpty() || meta.loot.isEmpty() && !isCustom(meta)) {
            meta.errors.add("Metadata is missing the central island, bounds, bridges or loot");
        }
        for (int i = 0; i < meta.teamIslands.size(); i++) {
            MapMetadata.Region a = meta.teamIslands.get(i);
            MapMetadata.Region center = meta.centralIsland;
            if (center != null && Math.hypot(a.centerX() - center.centerX(), a.centerZ() - center.centerZ()) < a.radius() + center.radius()) {
                meta.errors.add("Region " + a.id() + " overlaps the central island");
            }
            for (int j = i + 1; j < meta.teamIslands.size(); j++) {
                MapMetadata.Region b = meta.teamIslands.get(j);
                if (Math.hypot(a.centerX() - b.centerX(), a.centerZ() - b.centerZ()) < a.radius() + b.radius()) {
                    meta.errors.add("Regions " + a.id() + " and " + b.id() + " overlap");
                }
            }
        }
    }

    private static void checkSpawns(MapMetadata meta, BlockVolume blocks, Walker walker) {
        meta.teamSpawns.forEach((team, points) -> {
            for (MapMetadata.Point p : points) {
                int x = (int) Math.floor(p.x());
                int y = (int) p.y();
                int z = (int) Math.floor(p.z());
                if (!walker.standable(x, y, z) || !walker.free(x, y + 1, z)) {
                    meta.errors.add("Unsafe spawn for team " + team + " at " + x + "," + y + "," + z + " on " + blocks.state(x, y - 1, z).name());
                }
                if (!meta.teamIslands.get(team).contains(p.x(), p.y(), p.z())) {
                    meta.errors.add("Spawn of team " + team + " is outside its island");
                }
            }
        });
    }

    private static void checkBalance(MapMetadata meta) {
        Map<String, Integer> first = meta.resources.get(0);
        ResourceBudget budget = ResourceBudget.forSize(ArenaSize.valueOf(meta.size));
        for (int team = 1; team < meta.teamCount; team++) {
            for (Map.Entry<String, Integer> entry : first.entrySet()) {
                int other = meta.resources.get(team).getOrDefault(entry.getKey(), 0);
                if (Math.abs(other - entry.getValue()) > Math.max(1, entry.getValue() * 0.02)) {
                    meta.errors.add("Unbalanced " + entry.getKey() + ": team 0 has " + entry.getValue() + ", team " + team + " has " + other);
                }
            }
        }
        for (ResourceBudget.Ore ore : ResourceBudget.Ore.values()) {
            int actual = first.getOrDefault(ore.name().toLowerCase(java.util.Locale.ROOT), 0);
            if (actual == 0) {
                meta.errors.add("No " + ore + " on the team islands");
            } else if (actual < budget.ores().get(ore) * 0.8) {
                meta.warnings.add("Only " + actual + " of " + budget.ores().get(ore) + " " + ore + " ore blocks were placed");
            }
        }
        if (first.getOrDefault("logs", 0) < budget.logs() * 0.8) {
            meta.warnings.add("Only " + first.get("logs") + " logs on the team islands");
        }
        if (first.getOrDefault("food", 0) == 0) {
            meta.errors.add("No food crops on the team islands");
        }
    }

    /** Walkability over a block volume: one block steps up, drops of up to three blocks, no swimming or parkour. */
    public static final class Walker {

        private final BlockVolume blocks;
        private final BlockRegistry.Shape[] shapes;

        public Walker(BlockVolume blocks) {
            this.blocks = blocks;
            this.shapes = new BlockRegistry.Shape[blocks.palette().size()];
            for (int i = 0; i < shapes.length; i++) {
                BlockState state = blocks.palette().state(i);
                shapes[i] = blocks.palette().registry().shape(state.name(), state.properties());
            }
        }

        private BlockRegistry.Shape shape(int x, int y, int z) {
            return shapes[blocks.get(x, y, z)];
        }

        public boolean free(int x, int y, int z) {
            return shape(x, y, z) == BlockRegistry.Shape.EMPTY;
        }

        public boolean standable(int x, int y, int z) {
            BlockRegistry.Shape feet = shape(x, y, z);
            if (feet != BlockRegistry.Shape.EMPTY && feet != BlockRegistry.Shape.LOW || !free(x, y + 1, z)) {
                return false;
            }
            return feet == BlockRegistry.Shape.LOW || shape(x, y - 1, z) == BlockRegistry.Shape.SOLID;
        }

        private int index(int x, int y, int z) {
            return ((y - blocks.minY()) * blocks.length() + z - blocks.minZ()) * blocks.width() + x - blocks.minX();
        }

        public BitSet flood(MapMetadata.Point start) {
            return flood((int) Math.floor(start.x()), (int) start.y(), (int) Math.floor(start.z()));
        }

        public BitSet flood(int sx, int sy, int sz) {
            BitSet visited = new BitSet(blocks.width() * blocks.length() * 120);
            int[] queue = new int[1 << 16];
            int head = 0;
            int tail = 0;
            visited.set(index(sx, sy, sz));
            queue[tail++] = pack(sx, sy, sz);
            while (head < tail) {
                int packed = queue[head++];
                int x = (packed & 1023) + blocks.minX();
                int z = (packed >> 10 & 1023) + blocks.minZ();
                int y = (packed >>> 20) + blocks.minY();
                for (int d = 0; d < 4; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                    int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (!blocks.contains(nx, y, nz)) {
                        continue;
                    }
                    int ny = Integer.MIN_VALUE;
                    if (standable(nx, y, nz)) {
                        ny = y;
                    } else if (free(x, y + 2, z) && standable(nx, y + 1, nz)) {
                        ny = y + 1;
                    } else if (free(nx, y, nz) && free(nx, y + 1, nz)) {
                        for (int drop = 1; drop <= 3; drop++) {
                            if (standable(nx, y - drop, nz)) {
                                ny = y - drop;
                                break;
                            }
                            if (!free(nx, y - drop, nz)) {
                                break;
                            }
                        }
                    }
                    if (ny == Integer.MIN_VALUE || ny <= blocks.minY() || visited.get(index(nx, ny, nz))) {
                        continue;
                    }
                    visited.set(index(nx, ny, nz));
                    if (tail == queue.length) {
                        queue = java.util.Arrays.copyOf(queue, queue.length * 2);
                    }
                    queue[tail++] = pack(nx, ny, nz);
                }
            }
            return visited;
        }

        private int pack(int x, int y, int z) {
            return (y - blocks.minY()) << 20 | (z - blocks.minZ()) << 10 | (x - blocks.minX());
        }

        public boolean near(BitSet visited, int x, int y, int z, int range) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dx = -range; dx <= range; dx++) {
                    for (int dz = -range; dz <= range; dz++) {
                        if (blocks.contains(x + dx, y + dy, z + dz) && visited.get(index(x + dx, y + dy, z + dz))) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }
    }
}
