package com.mineplexbridges.admin;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.BridgePlan;
import com.mineplexbridges.generator.BridgePlanner;
import com.mineplexbridges.generator.BridgeStyle;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.MapValidator;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.platform.SchedulerAdapter;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * Turns a hand-built arena into a map. Positions are collected in the arena's file under "setup"; enabling the arena
 * records the blocks between the corners, plans the bridges and validates the result like a generated map.
 */
public final class ArenaEditor {

    /** Problems are translation keys followed by their arguments. */
    public static final class SetupException extends Exception {
        public final String key;
        public final transient Object[] args;

        SetupException(String key, Object... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    private static final int MAX_SIDE = 700;
    private static final long MAX_BLOCKS = 80_000_000L;

    private final ConfigManager config;
    private final ArenaManager arenas;
    private final MapService maps;
    private final SchedulerAdapter scheduler;
    private final Logger logger;

    public ArenaEditor(ConfigManager config, ArenaManager arenas, MapService maps, SchedulerAdapter scheduler, Logger logger) {
        this.config = config;
        this.arenas = arenas;
        this.maps = maps;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    private static YamlConfiguration source(ArenaInstance arena) throws SetupException {
        if (arena.definition.strategy != ArenaDefinition.Strategy.REGION) {
            throw new SetupException("admin.setup.not-region", "arena", arena.id());
        }
        return arena.definition.source;
    }

    public void set(ArenaInstance arena, String name, Location at) throws IOException, SetupException {
        YamlConfiguration yaml = source(arena);
        if (!at.getWorld().getName().equals(arena.definition.world)) {
            throw new SetupException("admin.setup.wrong-world", "world", arena.definition.world);
        }
        yaml.set("setup." + name, List.of(at.getX(), at.getY(), at.getZ(), (double) at.getYaw()));
        arenas.save(arena.definition);
    }

    public void set(ArenaInstance arena, String name, int value) throws IOException, SetupException {
        source(arena).set("setup." + name, value);
        arenas.save(arena.definition);
    }

    private static MapMetadata.Point point(YamlConfiguration yaml, String name) {
        List<Double> v = yaml.getDoubleList("setup." + name);
        return v.size() < 4 ? null : new MapMetadata.Point(Math.floor(v.get(0)) + 0.5, Math.floor(v.get(1) + 0.01), Math.floor(v.get(2)) + 0.5, v.get(3).floatValue());
    }

    /** Names of positions that are still needed. */
    public List<String> missing(ArenaInstance arena) throws SetupException {
        YamlConfiguration yaml = source(arena);
        List<String> missing = new ArrayList<>();
        for (String name : List.of("pos1", "pos2", "lobby", "spectator")) {
            if (point(yaml, name) == null) {
                missing.add(name);
            }
        }
        for (int team = 0; team < arena.rules().teams; team++) {
            for (String part : List.of("spawn", "bridge-start", "bridge-end")) {
                if (point(yaml, "teams." + team + "." + part) == null) {
                    missing.add(arena.rules().colors.get(team).name().toLowerCase(java.util.Locale.ROOT) + " " + part);
                }
            }
        }
        return missing;
    }

    /** Whether there are positions to record. Pasted maps have none and are used as they are. */
    public boolean hasSetup(ArenaInstance arena) {
        return arena.definition.source.isConfigurationSection("setup");
    }

    /** Reads the blocks, builds the map and stores it under the arena's name. The result lists what is wrong with it. */
    public CompletableFuture<List<String>> record(ArenaInstance arena) throws SetupException {
        YamlConfiguration yaml = source(arena);
        List<String> missing = missing(arena);
        if (!missing.isEmpty()) {
            throw new SetupException("admin.setup.missing", "missing", String.join(", ", missing));
        }
        World world = Bukkit.getWorld(arena.definition.world);
        if (world == null) {
            throw new SetupException("admin.setup.wrong-world", "world", arena.definition.world);
        }
        MapMetadata.Point a = point(yaml, "pos1");
        MapMetadata.Point b = point(yaml, "pos2");
        int[] min = {(int) Math.floor(Math.min(a.x(), b.x())), (int) Math.max(world.getMinHeight(), Math.min(a.y(), b.y())), (int) Math.floor(Math.min(a.z(), b.z()))};
        int[] max = {(int) Math.floor(Math.max(a.x(), b.x())), (int) Math.min(world.getMaxHeight() - 1, Math.max(a.y(), b.y())), (int) Math.floor(Math.max(a.z(), b.z()))};
        long blocks = (long) (max[0] - min[0] + 1) * (max[1] - min[1] + 1) * (max[2] - min[2] + 1);
        if (max[0] - min[0] >= MAX_SIDE || max[2] - min[2] >= MAX_SIDE || blocks > MAX_BLOCKS) {
            throw new SetupException("admin.setup.too-large", "size", MAX_SIDE);
        }
        MapMetadata meta = metadata(arena, yaml, min, max);
        return snapshots(world, min, max).thenApplyAsync(chunks -> {
            ArenaMap map = build(meta, chunks, min, max, yaml.getInt("setup.bridge-width", arena.rules().bridgeWidth));
            new MapValidator().validate(map);
            if (map.metadata().errors.isEmpty()) {
                try {
                    maps.saveCustom(arena.id(), map);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
            return List.copyOf(map.metadata().errors);
        });
    }

    /** Loads the chunks a few at a time and copies them on the main thread; everything after that runs elsewhere. */
    private CompletableFuture<Map<Long, ChunkSnapshot>> snapshots(World world, int[] min, int[] max) {
        CompletableFuture<Map<Long, ChunkSnapshot>> result = new CompletableFuture<>();
        Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
        List<int[]> wanted = new ArrayList<>();
        for (int x = min[0] >> 4; x <= max[0] >> 4; x++) {
            for (int z = min[2] >> 4; z <= max[2] >> 4; z++) {
                wanted.add(new int[] {x, z});
            }
        }
        AtomicInteger next = new AtomicInteger();
        AtomicInteger open = new AtomicInteger(wanted.size());
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            int index = next.getAndIncrement();
            if (index >= wanted.size() || result.isDone()) {
                return;
            }
            int[] c = wanted.get(index);
            world.getChunkAtAsync(c[0], c[1], true).whenComplete((chunk, error) -> scheduler.main(() -> {
                if (error != null) {
                    result.completeExceptionally(error);
                    return;
                }
                snapshots.put(ArenaInstance.key(c[0], 0, c[1]), chunk.getChunkSnapshot(false, false, false));
                if (open.decrementAndGet() == 0) {
                    result.complete(snapshots);
                } else {
                    scheduler.later(1, step[0]);
                }
            }));
        };
        for (int i = 0; i < 4; i++) {
            step[0].run();
        }
        return result;
    }

    private MapMetadata metadata(ArenaInstance arena, YamlConfiguration yaml, int[] min, int[] max) {
        Ruleset rules = arena.rules();
        MapMetadata meta = new MapMetadata();
        meta.id = arena.id();
        meta.displayName = arena.id().replace('_', ' ');
        meta.theme = "custom";
        meta.category = "CUSTOM";
        meta.layout = "CUSTOM";
        meta.size = rules.size.name();
        meta.teamCount = rules.teams;
        meta.maxPlayers = rules.maximumPlayers();
        meta.bounds = MapMetadata.Region.cuboid("bounds", -1, min[0], min[1], min[2], max[0], max[1], max[2]);
        meta.minY = min[1];
        meta.waiting = point(yaml, "lobby");
        meta.spectator = point(yaml, "spectator");
        double centerX = 0;
        double centerZ = 0;
        for (int team = 0; team < rules.teams; team++) {
            MapMetadata.Point end = point(yaml, "teams." + team + ".bridge-end");
            centerX += end.x() / rules.teams;
            centerZ += end.z() / rules.teams;
        }
        double centerRadius = Double.MAX_VALUE;
        for (int team = 0; team < rules.teams; team++) {
            MapMetadata.Point spawn = point(yaml, "teams." + team + ".spawn");
            MapMetadata.Point start = point(yaml, "teams." + team + ".bridge-start");
            double radius = yaml.getInt("setup.teams." + team + ".radius", (int) Math.ceil(Math.hypot(start.x() - spawn.x(), start.z() - spawn.z())) + 1);
            meta.teamSpawns.put(team, List.of(spawn));
            meta.teamIslands.add(MapMetadata.Region.cylinder("team-" + team, team, spawn.x(), spawn.z(), radius, min[1], max[1]));
            centerRadius = Math.min(centerRadius, Math.hypot(spawn.x() - centerX, spawn.z() - centerZ) - radius);
        }
        meta.centralIsland = MapMetadata.Region.cylinder("center", -1, centerX, centerZ, Math.max(4, centerRadius * 0.75), min[1], max[1]);
        MapMetadata.Point w = meta.waiting;
        meta.protectedRegions.add(MapMetadata.Region.cuboid("waiting", -1, (int) w.x() - 6, (int) w.y() - 3, (int) w.z() - 6, (int) w.x() + 6, (int) w.y() + 5, (int) w.z() + 6));
        return meta;
    }

    private ArenaMap build(MapMetadata meta, Map<Long, ChunkSnapshot> chunks, int[] min, int[] max, int width) {
        long started = System.currentTimeMillis();
        StatePalette palette = new StatePalette(maps.registry());
        BlockVolume volume = new BlockVolume(palette, min[0], min[1], min[2], max[0], max[1], max[2]);
        Map<BlockData, Integer> ids = new HashMap<>();
        Map<String, Integer> replaced = new HashMap<>();
        for (int x = min[0]; x <= max[0]; x++) {
            for (int z = min[2]; z <= max[2]; z++) {
                ChunkSnapshot chunk = chunks.get(ArenaInstance.key(x >> 4, 0, z >> 4));
                for (int y = min[1]; y <= max[1]; y++) {
                    if (chunk.isSectionEmpty((y - minHeight(chunk)) >> 4)) {
                        continue;
                    }
                    BlockData data = chunk.getBlockData(x & 15, y, z & 15);
                    if (data.getMaterial().isAir()) {
                        continue;
                    }
                    int id = ids.computeIfAbsent(data, d -> {
                        try {
                            return palette.id(d.getAsString());
                        } catch (IllegalArgumentException e) {
                            // A block newer than the plugin's block list.
                            replaced.merge(d.getMaterial().name(), 1, Integer::sum);
                            return palette.id("stone");
                        }
                    });
                    volume.set(x, y, z, id);
                    if (data.getMaterial() == Material.CHEST) {
                        meta.loot.add(new MapMetadata.Loot(x, y, z, meta.centralIsland.contains(x + 0.5, y, z + 0.5) ? "rare" : "common"));
                    }
                }
            }
        }
        if (!replaced.isEmpty()) {
            logger.warning("Arena " + meta.id + " contains blocks this version cannot record; they become stone: " + replaced.keySet());
        }
        int water = Integer.MIN_VALUE;
        int[][] corners = {{min[0], min[2]}, {min[0], max[2]}, {max[0], min[2]}, {max[0], max[2]}};
        for (int[] corner : corners) {
            for (int y = max[1]; y >= min[1]; y--) {
                if (volume.state(corner[0], y, corner[1]).name().equals("water")) {
                    water = Math.max(water, y);
                    break;
                }
            }
        }
        meta.hazard = water == Integer.MIN_VALUE ? "VOID" : "WATER";
        meta.waterY = water == Integer.MIN_VALUE ? min[1] - 64 : water;
        meta.voidY = min[1];
        List<BridgePlan> bridges = new ArrayList<>();
        YamlConfiguration yaml = arenas.get(meta.id).definition.source;
        for (int team = 0; team < meta.teamCount; team++) {
            int[] from = surface(point(yaml, "teams." + team + ".bridge-start"));
            int[] to = surface(point(yaml, "teams." + team + ".bridge-end"));
            BridgePlan plan = BridgePlanner.plan("bridge-" + team, team, from, to, Math.max(3, Math.min(11, width)), BridgeStyle.STONE_ARCH, volume);
            bridges.add(plan);
            meta.bridges.add(new MapMetadata.Bridge(plan.id(), team, plan.width(), from, to, plan.path(), List.of("stone_bricks", "polished_andesite"), plan.blockCount(), plan.length()));
        }
        return new ArenaMap(meta, volume, bridges, List.of(), System.currentTimeMillis() - started);
    }

    /** The section index of a snapshot counts from the bottom of its world. */
    private static int minHeight(ChunkSnapshot chunk) {
        World world = Bukkit.getWorld(chunk.getWorldName());
        return world == null ? -64 : world.getMinHeight();
    }

    /** The administrator stands on the block where the bridge begins. */
    private static int[] surface(MapMetadata.Point p) {
        return new int[] {(int) Math.floor(p.x()), (int) p.y() - 1, (int) Math.floor(p.z())};
    }
}
