package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.lobby.LobbyGenerator;
import com.mineplexbridges.generator.maps.MapLibrary;
import com.mineplexbridges.schematic.BridgeMapFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapsTest {

    private static final BlockRegistry REGISTRY = new BlockRegistry();
    private static final MapLibrary LIBRARY = new MapLibrary();

    static Stream<String> maps() {
        return LIBRARY.ids().stream();
    }

    static Stream<String> lobbies() {
        return LobbyGenerator.ids().stream();
    }

    private static ArenaMap generate(String id, ArenaSize size, int teams) {
        return new MapGenerator(REGISTRY).generate(LIBRARY.find(id).orElseThrow(), size, teams, MapLibrary.defaultSeed(id));
    }

    @Test
    void theLibraryIsComplete() {
        assertEquals(20, LIBRARY.ids().size());
        assertEquals(5, LobbyGenerator.ids().size());
    }

    /** Duels use two teams, every other size four. */
    @ParameterizedTest
    @MethodSource("maps")
    void everyMapIsPlayableInEverySize(String id) {
        for (ArenaSize size : ArenaSize.values()) {
            int teams = size == ArenaSize.DUEL ? 2 : 4;
            ArenaMap map = generate(id, size, teams);
            assertEquals(List.of(), map.metadata().errors, id + " " + size);
            assertTrue(map.metadata().validated, id + " " + size);
            assertEquals(teams, map.metadata().teamSpawns.size());
        }
    }

    @Test
    void theSameSeedGivesTheSameMapAndAFileKeepsIt(@TempDir Path folder) throws IOException {
        ArenaMap first = generate("forest_kingdom", ArenaSize.SMALL, 4);
        ArenaMap second = generate("forest_kingdom", ArenaSize.SMALL, 4);
        same(first, second);
        Path file = folder.resolve("map.bmap");
        BridgeMapFile.write(first, file);
        ArenaMap read = BridgeMapFile.read(file, REGISTRY);
        same(first, read);
        assertEquals(first.metadata().toYaml(), read.metadata().toYaml());
        assertEquals(first.bridges().size(), read.bridges().size());
    }

    private static void same(ArenaMap a, ArenaMap b) {
        assertEquals(a.blocks().countBlocks(), b.blocks().countBlocks());
        for (int y = a.blocks().minY(); y <= a.blocks().maxY(); y++) {
            for (int z = a.blocks().minZ(); z <= a.blocks().maxZ(); z++) {
                for (int x = a.blocks().minX(); x <= a.blocks().maxX(); x++) {
                    if (!a.blocks().state(x, y, z).equals(b.blocks().state(x, y, z))) {
                        throw new AssertionError("Different block at " + x + " " + y + " " + z);
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("lobbies")
    void everyLobbyIsUsable(String id) {
        ArenaMap lobby = new LobbyGenerator(REGISTRY).generate(id, 1);
        assertEquals(List.of(), lobby.metadata().errors);
        assertNotNull(lobby.metadata().waiting);
        assertTrue(lobby.metadata().points.keySet().containsAll(LobbyGenerator.POINTS), id);
    }
}
