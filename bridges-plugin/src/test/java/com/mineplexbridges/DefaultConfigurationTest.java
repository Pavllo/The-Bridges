package com.mineplexbridges;

import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Settings;
import com.mineplexbridges.generator.maps.MapLibrary;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultConfigurationTest {

    @TempDir
    Path folder;
    private ConfigManager config;

    @BeforeEach
    void install() throws IOException {
        config = new ConfigManager(folder, Logger.getLogger("test"), new MapLibrary().ids());
        config.installDefaults();
    }

    @Test
    void theShippedFilesHaveNoProblems() throws IOException {
        Settings settings = config.load();
        assertEquals(List.of(), settings.problems());
        assertEquals(ConfigManager.MODES.size(), settings.modes().size());
        assertEquals(new MapLibrary().ids().size(), settings.maps().size());
    }

    @Test
    void everyShippedArenaFindsItsModeAndMaps() throws IOException {
        Settings settings = config.load();
        List<String> known = new MapLibrary().ids();
        assertEquals(ConfigManager.ARENAS.size(), config.names("arenas").size());
        for (String id : config.names("arenas")) {
            ArenaDefinition arena = new ArenaDefinition(id, config.yaml("arenas/" + id + ".yml", false));
            assertTrue(settings.modes().containsKey(arena.mode), id);
            assertFalse(arena.maps.isEmpty(), id);
            assertTrue(known.containsAll(arena.maps), id);
        }
    }

    @Test
    void aBrokenFileKeepsTheWorkingSettings() throws IOException {
        Settings working = config.load();
        Files.writeString(folder.resolve("kits.yml"), "kits: [unclosed");
        assertThrows(IOException.class, config::load);
        assertSame(working, config.get());
    }

    @Test
    void deletedArenasStayDeletedAndOwnChangesAreKept() throws IOException {
        Files.delete(folder.resolve("arenas/mega-1.yml"));
        Files.writeString(folder.resolve("config.yml"), "server: {address: my.server}");
        config.installDefaults();
        assertFalse(Files.exists(folder.resolve("arenas/mega-1.yml")));
        YamlConfiguration general = config.load().general();
        assertEquals("my.server", general.getString("server.address"));
        assertEquals("hr", general.getString("general.default-language"));
    }
}
