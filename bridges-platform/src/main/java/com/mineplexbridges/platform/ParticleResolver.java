package com.mineplexbridges.platform;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/** Finds particles by key and supplies the data some of them need. */
public final class ParticleResolver {

    private final Logger logger;
    private final Map<String, Particle> cache = new HashMap<>();
    private int perCallLimit = 60;

    public ParticleResolver(Logger logger) {
        this.logger = logger;
    }

    public void limit(int particlesPerCall) {
        perCallLimit = Math.max(0, particlesPerCall);
    }

    public Particle find(String name) {
        return cache.computeIfAbsent(name.toLowerCase(Locale.ROOT), text -> {
            NamespacedKey key = NamespacedKey.fromString(text);
            Particle particle = key == null ? null : Registry.PARTICLE_TYPE.get(key);
            if (particle == null) {
                logger.warning("Unknown particle '" + name + "', using 'crit'");
                return Particle.CRIT;
            }
            return particle;
        });
    }

    /** Shows the effect to the given players only, so personal settings can be respected. */
    public void spawn(Collection<? extends Player> viewers, Location at, String name, int count, double spread, double speed) {
        int amount = Math.min(count, perCallLimit);
        if (amount <= 0 || viewers.isEmpty() || name == null || name.isBlank() || name.equalsIgnoreCase("none")) {
            return;
        }
        Particle particle = find(name);
        Object data = null;
        Class<?> type = particle.getDataType();
        if (type == Particle.DustOptions.class) {
            data = new Particle.DustOptions(Color.fromRGB(0xFFAA00), 1.2f);
        } else if (type == BlockData.class) {
            data = Material.STONE.createBlockData();
        } else if (type == Color.class) {
            data = Color.WHITE;
        } else if (type == Float.class) {
            data = 0f;
        } else if (type == Integer.class) {
            data = 0;
        } else if (type != Void.class) {
            particle = Particle.CRIT;
        }
        for (Player viewer : viewers) {
            viewer.spawnParticle(particle, at, amount, spread, spread, spread, speed, data);
        }
    }
}
