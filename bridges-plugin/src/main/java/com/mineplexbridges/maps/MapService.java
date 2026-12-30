package com.mineplexbridges.maps;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.ArenaSize;
import com.mineplexbridges.generator.MapGenerator;
import com.mineplexbridges.generator.MapSpec;
import com.mineplexbridges.generator.MapValidator;
import com.mineplexbridges.generator.ResourceBudget;
import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.lobby.LobbyGenerator;
import com.mineplexbridges.generator.maps.MapLibrary;
import com.mineplexbridges.platform.BlockPalette;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.schematic.BridgeMapFile;
import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Supplies map templates: from memory, from the generated folder, or from the generator. Every request for the same
 * map shares one future, so two arenas never generate it twice.
 */
public final class MapService {

    /** A map in the size a mode needs. */
    public record Key(String map, ArenaSize size, int teams, int width) {
        String file() {
            return map + "-" + size.name().toLowerCase(Locale.ROOT) + "-" + teams + "-w" + width + ".bmap";
        }
    }

    private final ConfigManager config;
    private final SchedulerAdapter scheduler;
    private final BlockPalette palette;
    private final Logger logger;
    private final BlockRegistry registry = new BlockRegistry();
    private final MapLibrary library = new MapLibrary();
    private final Map<Object, CompletableFuture<LoadedMap>> loaded = new LinkedHashMap<>(16, 0.75f, true);
    private volatile long lastGenerationMillis;

    public MapService(ConfigManager config, SchedulerAdapter scheduler, BlockPalette palette, Logger logger) {
        this.config = config;
        this.scheduler = scheduler;
        this.palette = palette;
        this.logger = logger;
    }

    public MapLibrary library() {
        return library;
    }

    public BlockRegistry registry() {
        return registry;
    }

    public Path customFolder() {
        return config.folder().resolve("custom");
    }

    public Path generatedFolder() {
        return config.folder().resolve("generated");
    }

    public boolean isKnown(String map) {
        return SafeNames.isId(map) && (library.find(map).isPresent() || Files.isRegularFile(customFolder().resolve(map + ".bmap")));
    }

    public boolean isEnabled(String map) {
        YamlConfiguration yaml = config.get().maps().get(map);
        return yaml == null || yaml.getBoolean("enabled", true);
    }

    public String icon(String map) {
        YamlConfiguration yaml = config.get().maps().get(map);
        return yaml == null ? "MAP" : yaml.getString("icon", "MAP");
    }

    public String displayName(String map) {
        return library.find(map).map(MapSpec::name).orElseGet(() -> {
            // Pasted copies are named after the original with a number behind.
            String original = map.replaceFirst("_\\d+$", "");
            return library.find(original).map(MapSpec::name).orElse(map.replace('_', ' '));
        });
    }

    public Key key(String map, Ruleset rules) {
        YamlConfiguration yaml = config.get().maps().get(map);
        int width = yaml == null ? 0 : yaml.getInt("bridge-width", 0);
        return new Key(map, rules.size, rules.teams <= 2 ? 2 : 4, width >= 3 && width <= 11 ? width : rules.bridgeWidth);
    }

    public long lastGenerationMillis() {
        return lastGenerationMillis;
    }

    /** Main thread only, as are the other methods that return futures. */
    public CompletableFuture<LoadedMap> get(Key key) {
        return request(key, () -> library.find(key.map()).isPresent() ? builtIn(key) : custom(key.map()));
    }

    /** Built from scratch, replacing the stored file. */
    public CompletableFuture<LoadedMap> regenerate(Key key, Long seed) {
        loaded.remove(key);
        return request(key, () -> store(key, generate(key, seed)));
    }

    public CompletableFuture<LoadedMap> lobby(String id, long seed) {
        SafeNames.requireId(id);
        return request("lobby:" + id + ":" + seed, () -> {
            Path file = generatedFolder().resolve("lobby-" + id + "-" + seed + ".bmap");
            try {
                if (Files.exists(file)) {
                    return BridgeMapFile.read(file, registry);
                }
                ArenaMap map = new LobbyGenerator(registry).generate(id, seed);
                BridgeMapFile.write(map, file);
                return map;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private interface Source {
        ArenaMap load();
    }

    private CompletableFuture<LoadedMap> request(Object key, Source source) {
        CompletableFuture<LoadedMap> known = loaded.get(key);
        if (known != null && !known.isCompletedExceptionally()) {
            return known;
        }
        CompletableFuture<LoadedMap> future = scheduler.async(() -> new LoadedMap(source.load(), palette));
        loaded.put(key, future);
        int limit = config.get().performance("loaded-maps", 12, 1, 200);
        // Templates in use stay alive through the arenas that hold them; this only bounds the cache.
        var iterator = loaded.entrySet().iterator();
        while (loaded.size() > limit && iterator.hasNext()) {
            if (iterator.next().getValue().isDone()) {
                iterator.remove();
            }
        }
        return future;
    }

    /** For maps that were transformed after loading. */
    public LoadedMap wrap(ArenaMap map) {
        return new LoadedMap(map, palette);
    }

    public void forget(String map) {
        loaded.keySet().removeIf(key -> key instanceof Key k && k.map().equals(map));
    }

    private ArenaMap custom(String map) {
        try {
            return BridgeMapFile.read(SafeNames.child(customFolder(), SafeNames.requireId(map) + ".bmap"), registry);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void saveCustom(String id, ArenaMap map) throws IOException {
        BridgeMapFile.write(map, SafeNames.child(customFolder(), SafeNames.requireId(id) + ".bmap"));
    }

    private ArenaMap builtIn(Key key) {
        Path file = generatedFolder().resolve(key.file());
        if (Files.exists(file)) {
            try {
                return BridgeMapFile.read(file, registry);
            } catch (IOException e) {
                logger.warning("Regenerating " + key.map() + ": " + e.getMessage());
            }
        }
        return store(key, generate(key, null));
    }

    private ArenaMap store(Key key, ArenaMap map) {
        try {
            BridgeMapFile.write(map, generatedFolder().resolve(key.file()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return map;
    }

    /** Runs on a worker thread. */
    public ArenaMap generate(Key key, Long requestedSeed) {
        MapSpec spec = library.find(key.map()).orElseThrow(() -> new IllegalArgumentException("Unknown map " + key.map()));
        YamlConfiguration yaml = config.get().maps().get(key.map());
        long configured = yaml == null ? 0 : yaml.getLong("seed", 0);
        long seed = requestedSeed != null ? requestedSeed : configured != 0 ? configured : MapLibrary.defaultSeed(key.map());
        ResourceBudget budget = ResourceBudget.forSize(key.size());
        ConfigurationSection resources = yaml == null ? null : yaml.getConfigurationSection("resources");
        if (resources != null) {
            for (String name : resources.getKeys(false)) {
                int amount = Math.max(0, Math.min(600, resources.getInt(name)));
                if (name.equals("logs")) {
                    budget = budget.withLogs(amount);
                    continue;
                }
                try {
                    budget = budget.with(ResourceBudget.Ore.valueOf(name.toUpperCase(Locale.ROOT)), amount);
                } catch (IllegalArgumentException e) {
                    logger.warning("maps/" + key.map() + ".yml > resources." + name + ": unknown resource");
                }
            }
        }
        ArenaMap map = new MapGenerator(registry).generate(spec, key.size(), key.teams(), seed, budget, key.width());
        lastGenerationMillis = map.generationMillis();
        logger.info("Generated " + key.map() + " (" + key.size() + ", " + key.teams() + " teams) in " + map.generationMillis() + " ms");
        if (!map.metadata().validated) {
            logger.warning("Map " + key.map() + " did not pass validation: " + map.metadata().errors);
        }
        return map;
    }

    public List<String> validate(LoadedMap map) {
        new MapValidator().validate(map.map());
        List<String> messages = new ArrayList<>(map.meta().errors);
        map.meta().warnings.forEach(w -> messages.add("(warning) " + w));
        return messages;
    }

    public int cached() {
        return loaded.size();
    }
}
