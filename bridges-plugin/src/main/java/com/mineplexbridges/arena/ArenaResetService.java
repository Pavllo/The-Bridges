package com.mineplexbridges.arena;

import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.maps.LoadedMap;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.maps.StructurePaster;
import com.mineplexbridges.maps.VolumeChunkGenerator;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.platform.WorldAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Prepares and removes stages. Instance arenas get a new world made from the template and lose it afterwards; region
 * arenas are repaired block by block. World operations run one at a time with a pause in between.
 */
public final class ArenaResetService {

    private static final int PAUSE_TICKS = 10;

    private final Plugin plugin;
    private final ConfigManager config;
    private final MapService maps;
    private final WorldAdapter worlds;
    private final StructurePaster paster;
    private final SchedulerAdapter scheduler;
    private final Logger logger;
    private final Consumer<Player> evacuate;
    private final Deque<Runnable> queue = new ArrayDeque<>();
    private CompletableFuture<Void> loading = CompletableFuture.completedFuture(null);
    private boolean working;
    private int sequence;
    private volatile long lastResetMillis;
    private volatile long lastWorldMillis;

    public ArenaResetService(Plugin plugin, ConfigManager config, MapService maps, WorldAdapter worlds, StructurePaster paster, SchedulerAdapter scheduler,
                             Logger logger, Consumer<Player> evacuate) {
        this.plugin = plugin;
        this.config = config;
        this.maps = maps;
        this.worlds = worlds;
        this.paster = paster;
        this.scheduler = scheduler;
        this.logger = logger;
        this.evacuate = evacuate;
    }

    public long lastResetMillis() {
        return lastResetMillis;
    }

    /** Main thread time of the last world creation. */
    public long lastWorldMillis() {
        return lastWorldMillis;
    }

    private void enqueue(Runnable work) {
        queue.add(work);
        if (!working) {
            working = true;
            next();
        }
    }

    private void next() {
        Runnable work = queue.poll();
        if (work == null) {
            working = false;
            return;
        }
        try {
            work.run();
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "World operation failed", e);
        }
        scheduler.later(PAUSE_TICKS, this::next);
    }

    /** Builds a stage for the arena and hands it over once its spawns are loaded. */
    public CompletableFuture<Stage> prepare(ArenaInstance arena, String map) {
        CompletableFuture<Stage> result = new CompletableFuture<>();
        long started = System.currentTimeMillis();
        scheduler.sync(maps.get(maps.key(map, arena.rules())), loaded -> {
            List<String> problems = problems(arena, loaded);
            if (!problems.isEmpty()) {
                result.completeExceptionally(new IllegalStateException("Map " + map + " cannot be used: " + problems));
                return;
            }
            if (arena.definition.strategy == ArenaDefinition.Strategy.REGION) {
                repair(arena, loaded, started, result);
                return;
            }
            enqueue(() -> {
                try {
                    long create = System.nanoTime();
                    String name = WorldAdapter.INSTANCE_PREFIX + arena.id() + "_" + Long.toString(System.currentTimeMillis(), 36) + sequence++;
                    World world = worlds.createInstance(name, new VolumeChunkGenerator(loaded), arena.rules().mobs);
                    lastWorldMillis = (System.nanoTime() - create) / 1_000_000;
                    preload(new Stage(loaded, world, true), started, result);
                } catch (RuntimeException e) {
                    result.completeExceptionally(e);
                }
            });
        }, result::completeExceptionally);
        return result;
    }

    private static List<String> problems(ArenaInstance arena, LoadedMap loaded) {
        MapMetadata meta = loaded.meta();
        List<String> problems = new ArrayList<>();
        if (!meta.errors.isEmpty()) {
            problems.addAll(meta.errors);
        }
        if (meta.teamCount < arena.rules().teams) {
            problems.add("it has " + meta.teamCount + " teams but the mode needs " + arena.rules().teams);
        }
        return problems;
    }

    private void repair(ArenaInstance arena, LoadedMap loaded, long started, CompletableFuture<Stage> result) {
        World world = Bukkit.getWorld(arena.definition.world);
        if (world == null) {
            result.completeExceptionally(new IllegalStateException("World '" + arena.definition.world + "' is not loaded"));
            return;
        }
        Stage stage = new Stage(loaded, world, false);
        removeEntities(stage);
        StructurePaster.Job job = paster.paste(world, loaded, true, arena.id());
        scheduler.sync(job.done, finished -> {
            if (Boolean.TRUE.equals(finished)) {
                removeEntities(stage);
                preload(stage, started, result);
            } else {
                result.completeExceptionally(new IllegalStateException("The repair was cancelled"));
            }
        });
    }

    /** Everything except players inside the bounds of a region arena. */
    public static void removeEntities(Stage stage) {
        MapMetadata.Region b = stage.meta().bounds;
        for (Entity entity : stage.world().getEntities()) {
            if (!(entity instanceof Player) && b.contains(entity.getX(), Math.max(b.minY(), entity.getY()), entity.getZ())) {
                entity.remove();
            }
        }
    }

    /** One arena after the other, so the first ones open early instead of all of them opening late. */
    private void preload(Stage stage, long started, CompletableFuture<Stage> result) {
        CompletableFuture<Void> before = loading;
        CompletableFuture<Void> own = new CompletableFuture<>();
        loading = own;
        result.whenComplete((ignored, error) -> own.complete(null));
        before.thenRun(() -> scheduler.main(() -> {
            try {
                load(stage, started, result);
            } catch (RuntimeException e) {
                result.completeExceptionally(e);
            }
        }));
    }

    private void load(Stage stage, long started, CompletableFuture<Stage> result) {
        int radius = config.get().performance("preload-radius-chunks", 3, 0, 8);
        Set<Long> wanted = new HashSet<>();
        List<MapMetadata.Point> points = new ArrayList<>(List.of(stage.meta().waiting));
        stage.meta().teamSpawns.values().forEach(list -> points.add(list.get(0)));
        for (MapMetadata.Point point : points) {
            int cx = (int) Math.floor(point.x()) >> 4;
            int cz = (int) Math.floor(point.z()) >> 4;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    wanted.add(Chunk.getChunkKey(cx + dx, cz + dz));
                }
            }
        }
        CompletableFuture<?>[] chunks = wanted.stream().map(key -> stage.world().getChunkAtAsync((int) (long) key, (int) (key >> 32), true)
                .thenAccept(chunk -> scheduler.main(() -> {
                    if (stage.instance() && Bukkit.getWorld(stage.world().getUID()) != null) {
                        chunk.addPluginChunkTicket(plugin);
                    }
                }))).toArray(CompletableFuture[]::new);
        scheduler.sync(CompletableFuture.allOf(chunks), ignored -> {
            lastResetMillis = System.currentTimeMillis() - started;
            result.complete(stage);
        }, result::completeExceptionally);
    }

    /** Removes the world of a finished stage. Region stages stay; they are repaired by the next {@link #prepare}. */
    public void dispose(Stage stage) {
        if (stage != null && stage.instance()) {
            enqueue(() -> unload(stage.world(), 0));
        }
    }

    private void unload(World world, int attempt) {
        world.getPlayers().forEach(evacuate);
        world.removePluginChunkTickets(plugin);
        Path folder = worlds.unload(world);
        if (folder != null) {
            String name = world.getName();
            scheduler.async(() -> worlds.delete(folder, name));
        } else if (attempt < 10) {
            scheduler.later(20, () -> unload(world, attempt + 1));
        } else {
            logger.severe("World " + world.getName() + " could not be unloaded; it will be removed at the next start");
        }
    }

    /** Unloads every instance at once while the server stops, also those still being prepared. Leftover folders are removed at the next start. */
    public void shutdown() {
        for (World world : List.copyOf(Bukkit.getWorlds())) {
            if (WorldAdapter.isInstanceName(world.getName())) {
                world.getPlayers().forEach(evacuate);
                Path folder = worlds.unload(world);
                if (folder != null) {
                    worlds.delete(folder, world.getName());
                }
            }
        }
    }
}
