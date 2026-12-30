package com.mineplexbridges.generator.maps;

import com.mineplexbridges.generator.MapSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** All built-in arena concepts by id. */
public final class MapLibrary {

    private final Map<String, MapSpec> maps = new LinkedHashMap<>();

    public MapLibrary() {
        List<MapSpec> all = new ArrayList<>(ClassicMaps.all());
        all.addAll(ModernMaps.all());
        for (MapSpec spec : all) {
            maps.put(spec.id(), spec);
        }
    }

    public Optional<MapSpec> find(String id) {
        return Optional.ofNullable(maps.get(id));
    }

    public List<MapSpec> all() {
        return List.copyOf(maps.values());
    }

    public List<String> ids() {
        return List.copyOf(maps.keySet());
    }

    /** Seed used when an administrator does not give one, so default maps are identical on every server. */
    public static long defaultSeed(String id) {
        return 1000L + Math.floorMod(id.hashCode(), 900_000);
    }
}
