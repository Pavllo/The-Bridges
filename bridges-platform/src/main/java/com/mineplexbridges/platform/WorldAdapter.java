package com.mineplexbridges.platform;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.generator.ChunkGenerator;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Creates, unloads and deletes the plugin's own worlds. Only folders with the instance prefix that also carry the
 * plugin's marker file can ever be deleted, and never while the world is loaded.
 */
public final class WorldAdapter {

    public static final String INSTANCE_PREFIX = "bridges_inst_";
    private static final String MARKER = "mineplexbridges-instance";
    private static final String EMPTY = "{\"layers\":[],\"biome\":\"minecraft:plains\"}";
    private static final Pattern INSTANCE = Pattern.compile("bridges_inst_[a-z0-9_-]{1,80}");

    private final Logger logger;

    public WorldAdapter(Logger logger) {
        this.logger = logger;
    }

    public static boolean isInstanceName(String name) {
        return INSTANCE.matcher(name).matches();
    }

    public World createInstance(String name, ChunkGenerator generator, boolean mobs) {
        if (!isInstanceName(name) || Bukkit.getWorld(name) != null) {
            throw new IllegalArgumentException("Not a free instance name: " + name);
        }
        World world = create(name, generator);
        world.setAutoSave(false);
        configure(world, mobs);
        try {
            Files.writeString(folder(world).resolve(MARKER), name);
        } catch (IOException e) {
            logger.warning("Could not mark " + name + "; its folder will have to be deleted by hand: " + e.getMessage());
        }
        return world;
    }

    public World create(String name, ChunkGenerator generator) {
        // An empty flat world underneath: the server would otherwise calculate its normal terrain noise for every chunk
        // and throw it away, which makes a new arena take ten times as long.
        World world = new WorldCreator(name).type(WorldType.FLAT).generatorSettings(EMPTY).generator(generator).generateStructures(false).createWorld();
        if (world == null) {
            throw new IllegalStateException("The server refused to create world " + name);
        }
        return world;
    }

    public void configure(World world, boolean mobs) {
        world.setDifficulty(Difficulty.NORMAL);
        world.setTime(6000);
        world.setStorm(false);
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.SPAWN_MOBS, mobs);
        world.setGameRule(GameRules.SPAWN_MONSTERS, mobs);
        world.setGameRule(GameRules.SPAWN_PATROLS, false);
        world.setGameRule(GameRules.SPAWN_PHANTOMS, false);
        world.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        world.setGameRule(GameRules.RAIDS, false);
        world.setGameRule(GameRules.IMMEDIATE_RESPAWN, true);
        world.setGameRule(GameRules.SHOW_DEATH_MESSAGES, false);
        world.setGameRule(GameRules.SHOW_ADVANCEMENT_MESSAGES, false);
        // The vanilla locator bar would reveal every opponent through walls.
        world.setGameRule(GameRules.LOCATOR_BAR, false);
        world.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        world.setGameRule(GameRules.WATER_SOURCE_CONVERSION, false);
        world.setGameRule(GameRules.RESPAWN_RADIUS, 0);
    }

    private static Path folder(World world) {
        File folder = world.getWorldFolder();
        return folder.toPath().toAbsolutePath().normalize();
    }

    /** Unloads without saving. Returns the folder to delete, or null when the world must stay. */
    public Path unload(World world) {
        if (!isInstanceName(world.getName())) {
            throw new IllegalArgumentException("Refusing to unload foreign world " + world.getName());
        }
        if (!world.getPlayers().isEmpty()) {
            return null;
        }
        Path folder = folder(world);
        return Bukkit.unloadWorld(world, false) ? folder : null;
    }

    /** Deletes one instance folder. Safe to call off the main thread. */
    public boolean delete(Path folder, String name) {
        Path root = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        Path target = folder.toAbsolutePath().normalize();
        try {
            if (!isInstanceName(name) || !target.startsWith(root) || target.equals(root) || !target.getFileName().toString().equals(name)
                    || Files.isSymbolicLink(target) || !Files.isRegularFile(target.resolve(MARKER)) || !name.equals(Files.readString(target.resolve(MARKER)).trim())) {
                logger.warning("Not deleting " + target + ": it is not a marked arena instance");
                return false;
            }
            Files.walkFileTree(target, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                    if (error != null) {
                        throw error;
                    }
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
            return true;
        } catch (IOException e) {
            logger.warning("Could not delete " + target + ": " + e.getMessage());
            return false;
        }
    }

    /** Removes instance folders left behind by a crash. Must run before any instance is created. */
    public int recover() {
        int deleted = 0;
        Path root = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
        try (var found = Files.find(root, 5, (path, attributes) -> attributes.isDirectory() && isInstanceName(path.getFileName().toString()))) {
            for (Path path : found.toList()) {
                String name = path.getFileName().toString();
                if (Bukkit.getWorld(name) == null && Files.isRegularFile(path.resolve(MARKER)) && delete(path, name)) {
                    deleted++;
                }
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            logger.warning("Could not look for old arena instances: " + e.getMessage());
        }
        return deleted;
    }
}
