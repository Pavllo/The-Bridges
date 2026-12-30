package com.mineplexbridges.integration;

import com.mineplexbridges.config.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Connects optional plugins. Every connection lives in its own class that is only loaded when the other plugin is
 * there, so a missing or incompatible one never stops this plugin.
 */
public final class IntegrationManager {

    @FunctionalInterface
    public interface Hook {
        void connect() throws Exception;
    }

    private final ConfigManager config;
    private final Logger logger;
    private final Map<String, String> states = new LinkedHashMap<>();

    public IntegrationManager(ConfigManager config, Logger logger) {
        this.config = config;
        this.logger = logger;
    }

    public void connect(String plugin, Hook hook) {
        connect(plugin, plugin.toLowerCase(java.util.Locale.ROOT), hook);
    }

    public void connect(String plugin, String setting, Hook hook) {
        Plugin found = Bukkit.getPluginManager().getPlugin(plugin);
        if (found == null || !found.isEnabled()) {
            states.putIfAbsent(plugin, "-");
            return;
        }
        if (!config.get().general().getBoolean("integrations." + setting, true)) {
            states.put(plugin, "off");
            return;
        }
        try {
            hook.connect();
            states.put(plugin, found.getPluginMeta().getVersion());
            logger.info("Connected to " + plugin + " " + found.getPluginMeta().getVersion());
        } catch (Exception | LinkageError e) {
            states.put(plugin, "error");
            logger.log(Level.WARNING, plugin + " is installed but could not be connected; continuing without it", e);
        }
    }

    public boolean isConnected(String plugin) {
        String state = states.get(plugin);
        return state != null && !state.equals("-") && !state.equals("off") && !state.equals("error");
    }

    /** Plugin name to version, "-" when absent. */
    public Map<String, String> states() {
        return states;
    }
}
