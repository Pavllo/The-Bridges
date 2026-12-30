package com.mineplexbridges.maps;

import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.block.BlockVolume;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;

/** Copies a finished map into an otherwise empty world while the server generates its chunks. */
public final class VolumeChunkGenerator extends ChunkGenerator {

    private final LoadedMap map;

    public VolumeChunkGenerator(LoadedMap map) {
        this.map = map;
    }

    @Override
    public void generateNoise(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData chunk) {
        BlockVolume volume = map.map().blocks();
        for (int sectionY = chunk.getMinHeight() >> 4; sectionY < chunk.getMaxHeight() >> 4; sectionY++) {
            short[] section = volume.section(chunkX, sectionY, chunkZ);
            if (section == null) {
                continue;
            }
            for (int cell = 0; cell < 4096; cell++) {
                if (section[cell] != 0) {
                    chunk.setBlock(cell & 15, sectionY << 4 | cell >> 8, cell >> 4 & 15, map.data(section[cell]));
                }
            }
        }
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo world) {
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo info, int x, int y, int z) {
                return Biome.PLAINS;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo info) {
                return List.of(Biome.PLAINS);
            }
        };
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        MapMetadata.Point p = map.meta().waiting;
        return new Location(world, p.x(), p.y(), p.z(), p.yaw(), 0);
    }
}
