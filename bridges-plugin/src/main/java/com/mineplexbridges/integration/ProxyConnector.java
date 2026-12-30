package com.mineplexbridges.integration;

import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.mineplexbridges.config.ConfigManager;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Sends players to another server through BungeeCord or Velocity. */
public final class ProxyConnector {

    private static final String CHANNEL = "BungeeCord";

    private final Plugin plugin;
    private final ConfigManager config;

    public ProxyConnector(Plugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
    }

    /** False when no proxy is configured. */
    public boolean hub(Player player) {
        String server = config.get().general().getString("proxy.hub-server", "");
        if (!config.get().general().getBoolean("proxy.enabled", false) || server.isBlank()) {
            return false;
        }
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(server);
        player.sendPluginMessage(plugin, CHANNEL, out.toByteArray());
        return true;
    }
}
