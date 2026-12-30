package com.mineplexbridges.platform;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Turns block state strings into BlockData, with a similar block when this server does not know the original. */
public final class BlockPalette {

    private final MaterialResolver materials;
    private final Map<String, BlockData> cache = new ConcurrentHashMap<>();

    public BlockPalette(MaterialResolver materials) {
        this.materials = materials;
    }

    /** The result is shared; clone it before changing it. */
    public BlockData resolve(String state) {
        return cache.computeIfAbsent(state, this::create);
    }

    private BlockData create(String state) {
        try {
            return Bukkit.createBlockData(state.contains(":") ? state : "minecraft:" + state);
        } catch (IllegalArgumentException unknown) {
            int bracket = state.indexOf('[');
            Material material = materials.resolve(bracket < 0 ? state : state.substring(0, bracket), Material.STONE);
            Material block = material.isBlock() ? material : Material.STONE;
            if (bracket >= 0) {
                try {
                    return Bukkit.createBlockData(block, state.substring(bracket));
                } catch (IllegalArgumentException differentProperties) {
                    return block.createBlockData();
                }
            }
            return block.createBlockData();
        }
    }
}
