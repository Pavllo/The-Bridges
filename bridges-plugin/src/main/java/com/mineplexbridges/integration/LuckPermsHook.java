package com.mineplexbridges.integration;

import com.mineplexbridges.listeners.SessionListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.luckperms.api.LuckPerms;
import org.bukkit.Bukkit;

/** Shows the rank prefix in chat. Permissions work with any permission plugin and need no connection. */
public final class LuckPermsHook {

    private LuckPermsHook() {
    }

    public static void connect(SessionListener chat) {
        LuckPerms api = Bukkit.getServicesManager().load(LuckPerms.class);
        if (api == null) {
            throw new IllegalStateException("the LuckPerms service is missing");
        }
        chat.chatPrefix(player -> {
            String prefix = api.getPlayerAdapter(org.bukkit.entity.Player.class).getMetaData(player).getPrefix();
            return prefix == null || prefix.isBlank() ? Component.empty() : LegacyComponentSerializer.legacyAmpersand().deserialize(prefix.strip() + " ");
        });
    }
}
