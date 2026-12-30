package com.mineplexbridges.platform;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parsed server version. Works for the old scheme (1.21.11) and the year-based one (26.3). */
public record VersionAdapter(String raw, int major, int minor, int patch) implements Comparable<VersionAdapter> {

    private static final Pattern NUMBERS = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private static final VersionAdapter MINIMUM = parse("1.21.11");

    public static VersionAdapter parse(String text) {
        Matcher matcher = NUMBERS.matcher(text);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Unknown server version: " + text);
        }
        return new VersionAdapter(text, Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3)));
    }

    public boolean isSupported() {
        return compareTo(MINIMUM) >= 0;
    }

    public boolean isAtLeast(int wantedMajor, int wantedMinor, int wantedPatch) {
        return compareTo(new VersionAdapter("", wantedMajor, wantedMinor, wantedPatch)) >= 0;
    }

    @Override
    public int compareTo(VersionAdapter other) {
        int result = Integer.compare(major, other.major);
        result = result != 0 ? result : Integer.compare(minor, other.minor);
        return result != 0 ? result : Integer.compare(patch, other.patch);
    }
}
