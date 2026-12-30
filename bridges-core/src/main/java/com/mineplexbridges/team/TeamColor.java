package com.mineplexbridges.team;

/** Built-in team colours. The first four match the generated maps. */
public enum TeamColor {
    RED("&c", 0xFF5555, "RED"), BLUE("&9", 0x5555FF, "BLUE"), GREEN("&a", 0x55FF55, "GREEN"), YELLOW("&e", 0xFFFF55, "YELLOW"),
    AQUA("&b", 0x55FFFF, "LIGHT_BLUE"), PINK("&d", 0xFF55FF, "PINK"), WHITE("&f", 0xFFFFFF, "WHITE"), GRAY("&7", 0xAAAAAA, "GRAY");

    private final String code;
    private final int rgb;
    private final String dye;

    TeamColor(String code, int rgb, String dye) {
        this.code = code;
        this.rgb = rgb;
        this.dye = dye;
    }

    public String code() { return code; }

    public int rgb() { return rgb; }

    /** Prefix of the dyed block and item names, e.g. RED for RED_WOOL. */
    public String dye() { return dye; }
}
