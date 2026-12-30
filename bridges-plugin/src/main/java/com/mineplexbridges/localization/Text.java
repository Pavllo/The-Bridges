package com.mineplexbridges.localization;

/** A placeholder value that is itself a translation, such as the name of a kit or a team. */
public record Text(String key, Object... args) {
    public static Text of(String key, Object... args) {
        return new Text(key, args);
    }
}
