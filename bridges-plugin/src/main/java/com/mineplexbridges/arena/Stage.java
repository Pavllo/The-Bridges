package com.mineplexbridges.arena;

import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.maps.LoadedMap;
import org.bukkit.Location;
import org.bukkit.World;

/** A map standing in a world, ready to be played on. */
public record Stage(LoadedMap map, World world, boolean instance) {

    public Location at(MapMetadata.Point point) {
        return new Location(world, point.x(), point.y(), point.z(), point.yaw(), 0);
    }

    public MapMetadata meta() {
        return map.meta();
    }
}
