package com.mineplexbridges.lobby;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.maps.LoadedMap;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.maps.VolumeChunkGenerator;
import com.mineplexbridges.platform.AttributeResolver;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.platform.WorldAdapter;
import com.mineplexbridges.player.SavedState;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Logger;

/** The main lobby: its world, its spawn, and who is currently in it. */
public final class LobbyManager {

    private static final String WORLD_PREFIX = "bridges_lobby_";

    private final ConfigManager config;
    private final MapService maps;
    private final WorldAdapter worlds;
    private final SchedulerAdapter scheduler;
    private final HotbarService hotbar;
    private final MessageService messages;
    private final AttributeResolver attributes;
    private final CosmeticManager cosmetics;
    private final Logger logger;
    private final Set<UUID> inside = new HashSet<>();
    private Location spawn;
    private MapMetadata generated;
    private Consumer<Map<String, Location>> pointListener = points -> { };
    private Predicate<Player> busy = player -> false;
    private Consumer<Player> entered = player -> { };

    public LobbyManager(ConfigManager config, MapService maps, WorldAdapter worlds, SchedulerAdapter scheduler, HotbarService hotbar, MessageService messages,
                        AttributeResolver attributes, CosmeticManager cosmetics, Logger logger) {
        this.config = config;
        this.maps = maps;
        this.worlds = worlds;
        this.scheduler = scheduler;
        this.hotbar = hotbar;
        this.messages = messages;
        this.attributes = attributes;
        this.cosmetics = cosmetics;
        this.logger = logger;
    }

    /**
     * @param points  receives the interaction points whenever the lobby changes
     * @param playing players who must not be moved to the lobby
     * @param arrived called for everyone who enters the lobby
     */
    public void connect(Consumer<Map<String, Location>> points, Predicate<Player> playing, Consumer<Player> arrived) {
        pointListener = points;
        busy = playing;
        entered = arrived;
    }

    /** Loads the configured lobby, generating it first if needed. */
    public void open() {
        YamlConfiguration lobby = config.get().lobby();
        generated = null;
        String worldName = lobby.getString("lobby.spawn.world", "");
        if (!worldName.isBlank()) {
            World world = Bukkit.getWorld(worldName);
            if (world == null && worldName.startsWith(WORLD_PREFIX)) {
                load(lobby.getString("lobby.map", "seasons_sanctuary"), lobby.getLong("lobby.seed", 1), true);
                return;
            }
            if (world != null) {
                spawn = configuredSpawn(world);
                ready();
                return;
            }
            logger.warning("lobby.yml > lobby.spawn.world: world '" + worldName + "' is not loaded, using the generated lobby");
        }
        load(lobby.getString("lobby.map", "seasons_sanctuary"), lobby.getLong("lobby.seed", 1), false);
    }

    private Location configuredSpawn(World world) {
        ConfigurationSection s = config.get().lobby().getConfigurationSection("lobby.spawn");
        return new Location(world, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    private CompletableFuture<Void> load(String id, long seed, boolean keepSpawn) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        scheduler.sync(maps.lobby(id, seed), loaded -> {
            World world = Bukkit.getWorld(WORLD_PREFIX + id);
            if (world == null) {
                world = worlds.create(WORLD_PREFIX + id, new VolumeChunkGenerator(loaded));
            }
            worlds.configure(world, false);
            generated = loaded.meta();
            MapMetadata.Point p = generated.waiting;
            spawn = keepSpawn ? configuredSpawn(world) : new Location(world, p.x(), p.y(), p.z(), p.yaw(), 0);
            ready();
            done.complete(null);
        }, error -> {
            logger.severe("The lobby could not be prepared; the main world is used instead");
            spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
            ready();
            done.completeExceptionally(error);
        });
        return done;
    }

    private void ready() {
        spawn.getWorld().setChunkForceLoaded(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4, true);
        pointListener.accept(points());
        logger.info("Lobby ready in world " + spawn.getWorld().getName());
        if (config.get().general().getBoolean("server.lobby-on-join", true)) {
            Bukkit.getOnlinePlayers().stream().filter(player -> !busy.test(player)).forEach(this::send);
        }
    }

    /** Generated interaction points plus those set by hand; a hand-made one with the same name wins. */
    private Map<String, Location> points() {
        Map<String, Location> points = new HashMap<>();
        if (generated != null) {
            generated.points.forEach((name, p) -> points.put(name, new Location(spawn.getWorld(), p.x(), p.y(), p.z(), p.yaw(), 0)));
        }
        ConfigurationSection custom = config.get().lobby().getConfigurationSection("custom-points");
        if (custom != null) {
            for (String name : custom.getKeys(false)) {
                World world = Bukkit.getWorld(custom.getString(name + ".world", ""));
                if (world != null) {
                    points.put(name, new Location(world, custom.getDouble(name + ".x"), custom.getDouble(name + ".y"), custom.getDouble(name + ".z"),
                            (float) custom.getDouble(name + ".yaw"), 0));
                }
            }
        }
        return points;
    }

    /** Switches to another generated lobby. */
    public CompletableFuture<Void> use(String id, long seed) throws IOException {
        YamlConfiguration lobby = config.yaml("lobby.yml", false);
        lobby.set("lobby.map", id);
        lobby.set("lobby.seed", seed);
        lobby.set("lobby.spawn.world", "");
        config.save("lobby.yml", lobby);
        config.load();
        return load(id, seed, false);
    }

    /** The structure was pasted into an existing world; its points become the custom points. */
    public void usePasted(LoadedMap pasted, World world) throws IOException {
        YamlConfiguration lobby = config.yaml("lobby.yml", false);
        MapMetadata.Point p = pasted.meta().waiting;
        writeSpawn(lobby, new Location(world, p.x(), p.y(), p.z(), p.yaw(), 0));
        lobby.set("lobby.void-y", pasted.meta().voidY);
        pasted.meta().points.forEach((name, point) -> writePoint(lobby, name, new Location(world, point.x(), point.y(), point.z(), point.yaw(), 0)));
        config.save("lobby.yml", lobby);
        config.load();
        open();
    }

    private static void writeSpawn(YamlConfiguration lobby, Location at) {
        lobby.set("lobby.spawn.world", at.getWorld().getName());
        lobby.set("lobby.spawn.x", at.getX());
        lobby.set("lobby.spawn.y", at.getY());
        lobby.set("lobby.spawn.z", at.getZ());
        lobby.set("lobby.spawn.yaw", (double) at.getYaw());
        lobby.set("lobby.spawn.pitch", (double) at.getPitch());
    }

    private static void writePoint(YamlConfiguration lobby, String name, Location at) {
        String path = "custom-points." + name + ".";
        lobby.set(path + "world", at.getWorld().getName());
        lobby.set(path + "x", at.getX());
        lobby.set(path + "y", at.getY());
        lobby.set(path + "z", at.getZ());
        lobby.set(path + "yaw", (double) at.getYaw());
    }

    public void setSpawn(Location at) throws IOException {
        YamlConfiguration lobby = config.yaml("lobby.yml", false);
        writeSpawn(lobby, at);
        config.save("lobby.yml", lobby);
        config.load();
        spawn = at.clone();
    }

    public void setPoint(String name, Location at) throws IOException {
        YamlConfiguration lobby = config.yaml("lobby.yml", false);
        writePoint(lobby, name, at);
        config.save("lobby.yml", lobby);
        config.load();
        pointListener.accept(points());
    }

    public Location spawn() {
        return spawn != null ? spawn.clone() : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    public boolean isLobbyWorld(World world) {
        return spawn != null && spawn.getWorld() == world;
    }

    public boolean isWeatherClear() {
        return config.get().lobby().getBoolean("lobby.clear-weather", true);
    }

    public void send(Player player) {
        SavedState.reset(player, GameMode.ADVENTURE, attributes);
        inside.add(player.getUniqueId());
        player.teleport(spawn());
        hotbar.lobby(player);
        entered.accept(player);
    }

    /** Only moves the player; used while the server stops. */
    public void evacuate(Player player) {
        player.teleport(spawn());
    }

    public void left(Player player) {
        inside.remove(player.getUniqueId());
    }

    public boolean isInside(Player player) {
        return inside.contains(player.getUniqueId());
    }

    /** Players who fell out of the lobby return to its spawn. */
    public void tick() {
        double voidY = generated != null && config.get().lobby().getString("lobby.spawn.world", "").isBlank() ? generated.voidY : config.get().lobby().getDouble("lobby.void-y", 20);
        for (UUID id : Set.copyOf(inside)) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                inside.remove(id);
            } else if (spawn != null && player.getWorld() == spawn.getWorld()) {
                if (player.getY() < voidY) {
                    player.setFallDistance(0);
                    player.teleport(spawn());
                } else if (cosmetics.selected(player, CosmeticDefinition.Category.LOBBY_TRAIL) != null && player.getCurrentInput().isForward()) {
                    cosmetics.trail(player);
                }
            }
        }
    }
}
