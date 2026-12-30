package com.mineplexbridges.arena;

import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Knows every arena, who is in which one, and keeps their stages ready. */
public final class ArenaManager {

    private final ConfigManager config;
    private final MapService maps;
    private final ArenaResetService resets;
    private final SchedulerAdapter scheduler;
    private final Logger logger;
    private final Map<String, ArenaInstance> arenas = new LinkedHashMap<>();
    private final Map<UUID, ArenaInstance> byPlayer = new HashMap<>();

    public ArenaManager(ConfigManager config, MapService maps, ArenaResetService resets, SchedulerAdapter scheduler, Logger logger) {
        this.config = config;
        this.maps = maps;
        this.resets = resets;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    public void load() throws IOException {
        for (String id : config.names("arenas")) {
            ArenaDefinition definition = new ArenaDefinition(id, config.yaml("arenas/" + id + ".yml", false));
            Ruleset rules = config.get().modes().get(definition.mode);
            if (rules == null) {
                logger.warning("arenas/" + id + ".yml: unknown mode '" + definition.mode + "', the arena is disabled");
                definition.enabled = false;
                rules = config.get().defaultMode();
            }
            add(definition, rules);
        }
    }

    private ArenaInstance add(ArenaDefinition definition, Ruleset rules) {
        ArenaInstance arena = new ArenaInstance(definition, rules, logger);
        arenas.put(definition.id, arena);
        if (definition.enabled) {
            open(arena);
        }
        return arena;
    }

    public ArenaInstance create(String id, String mode, List<String> mapIds, ArenaDefinition.Strategy strategy, String world) throws IOException {
        SafeNames.requireId(id);
        if (arenas.containsKey(id)) {
            throw new IllegalArgumentException("exists");
        }
        ArenaDefinition definition = new ArenaDefinition(id, new YamlConfiguration());
        definition.mode = mode;
        definition.maps.addAll(mapIds);
        definition.strategy = strategy;
        definition.world = world;
        definition.enabled = !mapIds.isEmpty();
        save(definition);
        return add(definition, config.get().modes().get(mode));
    }

    public void save(ArenaDefinition definition) throws IOException {
        config.save("arenas/" + definition.id + ".yml", definition.store());
    }

    /** The arena must be empty and closed. The configuration file is removed, map files are kept. */
    public void delete(ArenaInstance arena) throws IOException {
        arenas.remove(arena.id());
        resets.dispose(arena.stage());
        arena.stage(null);
        Files.deleteIfExists(SafeNames.child(config.folder().resolve("arenas"), arena.id() + ".yml"));
    }

    /** Maps of the arena that exist and are enabled. */
    public List<String> usableMaps(ArenaInstance arena) {
        return arena.definition.maps.stream().filter(maps::isKnown).filter(maps::isEnabled).toList();
    }

    /** Prepares the next stage and reopens the arena when it is ready. The arena is closed until then. */
    public void open(ArenaInstance arena) {
        List<String> usable = usableMaps(arena);
        if (usable.isEmpty()) {
            logger.warning("Arena " + arena.id() + " has no usable map and stays closed");
            arena.definition.enabled = false;
            return;
        }
        if (arena.isLoadingStage()) {
            return;
        }
        Ruleset fresh = config.get().modes().get(arena.definition.mode);
        if (fresh != null) {
            arena.rules(fresh);
        }
        if (arena.state() == GameState.WAITING && arena.participants().isEmpty()) {
            arena.clearMatch();
        }
        arena.loadingStage(true);
        String map = usable.get((int) (Math.random() * usable.size()));
        scheduler.sync(resets.prepare(arena, map), stage -> {
            arena.loadingStage(false);
            if (!arena.definition.enabled || arenas.get(arena.id()) != arena) {
                resets.dispose(stage);
                return;
            }
            arena.stage(stage);
            arena.clearMatch();
            if (arena.state() == GameState.RESETTING) {
                arena.machine.transition(GameState.WAITING);
            }
            logger.info("Arena " + arena.id() + " is ready on " + stage.meta().id + " (" + resets.lastResetMillis() + " ms)");
        }, error -> {
            arena.loadingStage(false);
            arena.definition.enabled = false;
            logger.log(Level.SEVERE, "Arena " + arena.id() + " could not be prepared and stays closed: " + error.getMessage());
        });
    }

    public Collection<ArenaInstance> all() {
        return arenas.values();
    }

    public ArenaInstance get(String id) {
        return arenas.get(id);
    }

    public ArenaInstance of(UUID player) {
        return byPlayer.get(player);
    }

    public ArenaInstance of(Player player) {
        return byPlayer.get(player.getUniqueId());
    }

    /** The participant if this player is alive in a running match, otherwise null. */
    public Participant fighter(Player player) {
        ArenaInstance arena = of(player);
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        return participant != null && participant.isAlive() && arena.state().isPlaying() ? participant : null;
    }

    public void bind(UUID player, ArenaInstance arena) {
        if (arena == null) {
            byPlayer.remove(player);
        } else {
            byPlayer.put(player, arena);
        }
    }

    /** The arena a location belongs to, or null. Instance worlds contain exactly one arena. */
    public ArenaInstance at(Location location) {
        for (ArenaInstance arena : arenas.values()) {
            if (arena.isHere(location)) {
                return arena;
            }
        }
        return null;
    }

    public List<Stage> stages() {
        List<Stage> stages = new ArrayList<>();
        for (ArenaInstance arena : arenas.values()) {
            stages.add(arena.stage());
            stages.add(arena.nextStage());
        }
        return stages;
    }

    /** Applies reloaded rules to arenas nobody is using; the others get them after their match. */
    public void refresh() {
        for (ArenaInstance arena : arenas.values()) {
            Ruleset fresh = config.get().modes().get(arena.definition.mode);
            if (fresh != null && arena.state() == GameState.WAITING && arena.participants().isEmpty() && arena.stage() != null) {
                boolean rebuild = !maps.key(arena.meta().id, fresh).equals(maps.key(arena.meta().id, arena.rules()));
                arena.rules(fresh);
                arena.clearMatch();
                if (rebuild && arena.definition.strategy == ArenaDefinition.Strategy.INSTANCE) {
                    resets.dispose(arena.stage());
                    arena.stage(null);
                    open(arena);
                }
            }
        }
    }
}
