package com.mineplexbridges.game;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.platform.ParticleResolver;
import com.mineplexbridges.platform.SoundResolver;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

/** Sounds, particles and fireworks, filtered by the server configuration and by each player's own settings. */
public final class Effects {

    private static final double PARTICLE_RANGE = 48 * 48;

    private final ConfigManager config;
    private final SoundResolver sounds;
    private final ParticleResolver particles;
    private final PlayerProfileManager profiles;

    public Effects(ConfigManager config, SoundResolver sounds, ParticleResolver particles, PlayerProfileManager profiles) {
        this.config = config;
        this.sounds = sounds;
        this.particles = particles;
        this.profiles = profiles;
    }

    private boolean wants(Player player, String setting) {
        PlayerProfile profile = profiles.get(player);
        return config.get().general().getBoolean("visuals." + setting, true) && (profile == null || !profile.setting(setting, "on").equals("off"));
    }

    public void sound(Player player, String name, float volume, float pitch) {
        if (wants(player, "sounds")) {
            sounds.find(name).ifPresent(sound -> player.playSound(player.getLocation(), sound, SoundCategory.MASTER, volume, pitch));
        }
    }

    public void sound(Collection<Player> players, String name, float volume, float pitch) {
        players.forEach(player -> sound(player, name, volume, pitch));
    }

    public void soundAt(Location at, String name, float volume, float pitch) {
        sounds.find(name).ifPresent(sound -> {
            for (Player player : at.getWorld().getPlayers()) {
                if (player.getLocation().distanceSquared(at) < 1024 && wants(player, "sounds")) {
                    player.playSound(at, sound, SoundCategory.MASTER, volume, pitch);
                }
            }
        });
    }

    public void particles(Location at, String name, int count, double spread, double speed) {
        List<Player> viewers = at.getWorld().getPlayers().stream()
                .filter(player -> player.getLocation().distanceSquared(at) < PARTICLE_RANGE && wants(player, "particles")).toList();
        particles.spawn(viewers, at, name, count, spread, speed);
    }

    public void firework(Location at, Color color) {
        if (!config.get().general().getBoolean("visuals.fireworks", true)) {
            return;
        }
        at.getWorld().spawn(at, Firework.class, firework -> {
            var meta = firework.getFireworkMeta();
            meta.addEffect(FireworkEffect.builder().withColor(color, Color.ORANGE).with(FireworkEffect.Type.BALL_LARGE).trail(true).build());
            meta.setPower(1);
            firework.setFireworkMeta(meta);
            firework.setPersistent(false);
        });
    }
}
