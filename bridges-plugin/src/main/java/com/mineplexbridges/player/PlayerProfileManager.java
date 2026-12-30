package com.mineplexbridges.player;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.storage.PlayerRepository;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Loads profiles before players enter the server and keeps them cached while they are online. */
public final class PlayerProfileManager implements Listener {

    private final PlayerRepository repository;
    private final SchedulerAdapter scheduler;
    private final Logger logger;
    private final ConfigManager config;
    private final Map<UUID, PlayerProfile> profiles = new ConcurrentHashMap<>();
    private Supplier<net.kyori.adventure.text.Component> failureMessage = net.kyori.adventure.text.Component::empty;

    public PlayerProfileManager(PlayerRepository repository, SchedulerAdapter scheduler, ConfigManager config, Logger logger) {
        this.repository = repository;
        this.scheduler = scheduler;
        this.config = config;
        this.logger = logger;
    }

    public void failureMessage(Supplier<net.kyori.adventure.text.Component> message) {
        failureMessage = message;
    }

    public void start() {
        long period = Math.max(20, config.get().storage().getLong("storage.save-interval-seconds", 120)) * 20;
        scheduler.timer(period, () -> profiles.values().forEach(this::save));
        for (Player player : Bukkit.getOnlinePlayers()) {
            load(player.getUniqueId(), player.getName()).thenAccept(profile -> profiles.put(profile.id(), profile));
        }
    }

    private java.util.concurrent.CompletableFuture<PlayerProfile> load(UUID id, String name) {
        String language = config.get().general().getString("general.default-language", "hr");
        return repository.load(id, name, language);
    }

    /** Runs on a login thread, so waiting for the database here never blocks the server. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            PlayerProfile profile = load(event.getUniqueId(), event.getName()).get(8, TimeUnit.SECONDS);
            profiles.put(event.getUniqueId(), profile);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, failureMessage.get());
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Could not load the profile of " + event.getUniqueId(), e);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, failureMessage.get());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        PlayerProfile profile = profiles.get(id);
        if (profile != null) {
            profile.lastSeen(System.currentTimeMillis());
            save(profile);
            // Match results may still arrive for a moment; they only update the database then.
            scheduler.later(20, () -> {
                if (Bukkit.getPlayer(id) == null) {
                    profiles.remove(id, profile);
                }
            });
        }
    }

    public void save(PlayerProfile profile) {
        if (profile.takeDirty()) {
            repository.savePreferences(profile).exceptionally(error -> {
                profile.markDirty();
                return null;
            });
        }
    }

    public PlayerProfile get(UUID id) {
        return profiles.get(id);
    }

    public PlayerProfile get(Player player) {
        return profiles.get(player.getUniqueId());
    }

    public String language(UUID id) {
        PlayerProfile profile = profiles.get(id);
        return profile == null ? null : profile.language();
    }

    public Collection<PlayerProfile> online() {
        return profiles.values();
    }

    public void saveAll() {
        profiles.values().forEach(this::save);
    }
}
