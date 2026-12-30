package com.mineplexbridges.statistics;

import java.util.Locale;

/** Every persistent player statistic. The column name is the lower-case constant name. */
public enum Stat {
    WINS, LOSSES, KILLS, DEATHS, ASSISTS, MATCHES, BRIDGES_CROSSED, BLOCKS_PLACED, BLOCKS_MINED, ORES_MINED, DAMAGE_DEALT, DAMAGE_RECEIVED, PLAYTIME;

    public String column() {
        return name().toLowerCase(Locale.ROOT);
    }
}
