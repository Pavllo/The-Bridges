package com.mineplexbridges.maps;

import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.block.StatePalette;
import com.mineplexbridges.platform.BlockPalette;
import org.bukkit.block.data.BlockData;

/** An immutable map template together with the server's block data for its palette. */
public final class LoadedMap {

    private final ArenaMap map;
    private final BlockData[] palette;

    LoadedMap(ArenaMap map, BlockPalette blocks) {
        this.map = map;
        StatePalette states = map.blocks().palette();
        palette = new BlockData[states.size()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = blocks.resolve(states.state(i).toString());
        }
    }

    public ArenaMap map() {
        return map;
    }

    public MapMetadata meta() {
        return map.metadata();
    }

    /** Shared instance, do not modify. */
    public BlockData data(int id) {
        return palette[id];
    }

    public BlockData dataAt(int x, int y, int z) {
        return palette[map.blocks().get(x, y, z)];
    }
}
