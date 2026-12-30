package com.mineplexbridges.platform;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/** Finds sounds by key, such as {@code block.note_block.pling}. Unknown sounds are reported once and stay silent. */
public final class SoundResolver {

    private final Logger logger;
    private final Map<String, Optional<Sound>> cache = new HashMap<>();

    public SoundResolver(Logger logger) {
        this.logger = logger;
    }

    public Optional<Sound> find(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("none")) {
            return Optional.empty();
        }
        return cache.computeIfAbsent(name, text -> {
            NamespacedKey key = NamespacedKey.fromString(text.toLowerCase(Locale.ROOT));
            Sound sound = key == null ? null : Registry.SOUNDS.get(key);
            if (sound == null) {
                logger.warning("Unknown sound '" + text + "', it will not be played");
            }
            return Optional.ofNullable(sound);
        });
    }
}
