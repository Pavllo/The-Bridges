package com.mineplexbridges.utilities;

/** Plural categories. Croatian: 1 sekunda, 2 sekunde, 5 sekundi, 11 sekundi, 21 sekunda. */
public enum Plural {
    ONE, FEW, OTHER;

    public static Plural of(String language, long amount) {
        long n = Math.abs(amount);
        if (!language.equalsIgnoreCase("hr")) {
            return n == 1 ? ONE : OTHER;
        }
        long lastTwo = n % 100;
        long last = n % 10;
        if (lastTwo >= 11 && lastTwo <= 14) {
            return OTHER;
        }
        return last == 1 ? ONE : last >= 2 && last <= 4 ? FEW : OTHER;
    }

    /** Picks from "one|few|other" (or "one|other"). */
    public static String choose(String language, long amount, String forms) {
        String[] parts = forms.split("\\|", -1);
        return switch (of(language, amount)) {
            case ONE -> parts[0];
            case FEW -> parts[Math.min(1, parts.length - 1)];
            case OTHER -> parts[parts.length - 1];
        };
    }
}
