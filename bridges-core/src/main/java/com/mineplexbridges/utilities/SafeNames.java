package com.mineplexbridges.utilities;

import java.io.IOException;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Guards every place where an administrator-supplied name becomes part of a path. */
public final class SafeNames {

    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,48}");

    private SafeNames() {
    }

    public static boolean isId(String value) {
        return value != null && ID.matcher(value).matches();
    }

    public static String requireId(String value) {
        if (!isId(value)) {
            throw new IllegalArgumentException("Invalid id: use 1-48 lower-case letters, digits, '-' or '_'");
        }
        return value;
    }

    /** Resolves a child and refuses anything that leaves the parent folder. */
    public static Path child(Path parent, String name) throws IOException {
        Path root = parent.toAbsolutePath().normalize();
        Path resolved = root.resolve(name).normalize();
        if (resolved.equals(root) || !resolved.startsWith(root)) {
            throw new IOException("Path leaves its folder: " + name);
        }
        return resolved;
    }
}
