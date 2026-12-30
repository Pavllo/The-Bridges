package com.mineplexbridges.utilities;

import java.util.Locale;

public final class Formats {

    private Formats() {
    }

    public static String clock(long seconds) {
        long s = Math.max(0, seconds);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60) : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    /** 1500 becomes 1.500 in Croatian and 1,500 in English. */
    public static String number(String language, long value) {
        String text = String.format(Locale.ROOT, "%,d", value);
        return language.equalsIgnoreCase("hr") ? text.replace(',', '.') : text;
    }

    public static String ratio(String language, long kills, long deaths) {
        String text = String.format(Locale.ROOT, "%.2f", kills / (double) Math.max(1, deaths));
        return language.equalsIgnoreCase("hr") ? text.replace('.', ',') : text;
    }
}
