package com.mineplexbridges.integration;

import com.mineplexbridges.localization.MessageService;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** Offers %bridges_...% to other plugins and resolves foreign placeholders in the language files. */
public final class PlaceholderApiHook extends PlaceholderExpansion {

    private final PlaceholderSource source;
    private final String version;

    private PlaceholderApiHook(PlaceholderSource source, String version) {
        this.source = source;
        this.version = version;
    }

    public static void connect(PlaceholderSource source, MessageService messages, String version) {
        if (!new PlaceholderApiHook(source, version).register()) {
            throw new IllegalStateException("the expansion was not accepted");
        }
        messages.external(PlaceholderAPI::setPlaceholders);
    }

    @Override
    public String getIdentifier() {
        return "bridges";
    }

    @Override
    public String getAuthor() {
        return "MineplexBridges";
    }

    @Override
    public String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        return source.value(player == null ? null : player.getUniqueId(), params);
    }
}
