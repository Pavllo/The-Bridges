package com.mineplexbridges.arena;

import com.mineplexbridges.localization.Text;
import com.mineplexbridges.team.TeamColor;

import java.util.ArrayList;
import java.util.List;

/** A team in a running match. The index matches the team numbers in the map metadata. */
public final class GameTeam {

    public final int index;
    public final TeamColor color;
    public final List<Participant> members = new ArrayList<>();

    public GameTeam(int index, TeamColor color) {
        this.index = index;
        this.color = color;
    }

    public long alive() {
        return members.stream().filter(Participant::isAlive).count();
    }

    public long kills() {
        return members.stream().mapToLong(m -> m.stat(com.mineplexbridges.statistics.Stat.KILLS)).sum();
    }

    /** Translated name in the team colour. */
    public Text display() {
        return Text.of("team." + color.name().toLowerCase(java.util.Locale.ROOT));
    }
}
