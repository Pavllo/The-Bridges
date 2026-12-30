package com.mineplexbridges.integration;

import io.github.miniplaceholders.api.Expansion;
import net.kyori.adventure.text.minimessage.tag.Tag;
import org.bukkit.entity.Player;

/** Offers {@code <bridges_...>} tags. */
public final class MiniPlaceholdersHook {

    private MiniPlaceholdersHook() {
    }

    public static void connect(PlaceholderSource source) {
        Expansion.Builder builder = Expansion.builder("bridges");
        for (String name : PlaceholderSource.PLAYER) {
            builder.audiencePlaceholder(Player.class, name, (player, queue, context) -> Tag.selfClosingInserting(net.kyori.adventure.text.Component.text(source.value(player.getUniqueId(), name))));
        }
        for (String name : PlaceholderSource.GLOBAL) {
            builder.globalPlaceholder(name, (queue, context) -> Tag.selfClosingInserting(net.kyori.adventure.text.Component.text(source.value(null, name))));
        }
        builder.build().register();
    }
}
