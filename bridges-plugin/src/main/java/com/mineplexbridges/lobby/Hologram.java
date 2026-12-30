package com.mineplexbridges.lobby;

import com.mineplexbridges.localization.MessageService;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Floating text that exists once per language; every player only sees the one in their own language. */
final class Hologram {

    private final Map<String, TextDisplay> displays = new HashMap<>();
    private final Function<String, Component> text;

    Hologram(Location at, Function<String, Component> text) {
        this.text = text;
        for (String language : MessageService.LANGUAGES) {
            displays.put(language, at.getWorld().spawn(at, TextDisplay.class, display -> {
                display.setVisibleByDefault(false);
                display.setPersistent(false);
                display.setBillboard(Display.Billboard.CENTER);
                display.setAlignment(TextDisplay.TextAlignment.CENTER);
                display.setBackgroundColor(Color.fromARGB(96, 0, 0, 0));
                display.setLineWidth(260);
                display.text(text.apply(language));
            }));
        }
    }

    void refresh() {
        displays.forEach((language, display) -> {
            Component next = text.apply(language);
            if (!next.equals(display.text())) {
                display.text(next);
            }
        });
    }

    void show(Plugin plugin, Player player, String language) {
        displays.forEach((key, display) -> {
            if (key.equals(language)) {
                player.showEntity(plugin, display);
            } else {
                player.hideEntity(plugin, display);
            }
        });
    }

    boolean isValid() {
        return displays.values().stream().allMatch(TextDisplay::isValid);
    }

    void remove() {
        displays.values().forEach(TextDisplay::remove);
    }
}
