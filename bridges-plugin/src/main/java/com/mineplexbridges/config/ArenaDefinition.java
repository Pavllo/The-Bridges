package com.mineplexbridges.config;

import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One file of the arenas folder. */
public final class ArenaDefinition {

    public enum Strategy { INSTANCE, REGION }

    public final String id;
    public boolean enabled;
    public String mode;
    public Strategy strategy;
    public String world;
    public final List<String> maps = new ArrayList<>();
    /** Editor data of arenas that are still being set up by hand. */
    public final YamlConfiguration source;

    public ArenaDefinition(String id, YamlConfiguration source) {
        this.id = SafeNames.requireId(id);
        this.source = source;
        this.enabled = source.getBoolean("enabled", false);
        this.mode = source.getString("mode", "classic").toLowerCase(Locale.ROOT);
        this.strategy = "REGION".equalsIgnoreCase(source.getString("strategy")) ? Strategy.REGION : Strategy.INSTANCE;
        this.world = source.getString("world", "");
        this.maps.addAll(source.getStringList("maps"));
    }

    public YamlConfiguration store() {
        source.set("id", id);
        source.set("enabled", enabled);
        source.set("mode", mode);
        source.set("strategy", strategy.name());
        source.set("world", world.isBlank() ? null : world);
        source.set("maps", maps);
        return source;
    }
}
