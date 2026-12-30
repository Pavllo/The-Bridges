package com.mineplexbridges.team;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.ConfigManager;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Team choice in the waiting lobby and the final distribution at the start. */
public final class TeamManager {

    private final ConfigManager config;
    private final Function<Collection<UUID>, Collection<Set<UUID>>> parties;

    public TeamManager(ConfigManager config, Function<Collection<UUID>, Collection<Set<UUID>>> parties) {
        this.config = config;
        this.parties = parties;
    }

    private TeamBalancer balancer(ArenaInstance arena) {
        return new TeamBalancer(arena.rules().teams, arena.rules().playersPerTeam, config.get().matchmaking().getInt("teams.max-difference", 1),
                config.get().matchmaking().getBoolean("teams.split-parties", false));
    }

    private static Map<UUID, Integer> choices(ArenaInstance arena) {
        Map<UUID, Integer> chosen = new HashMap<>();
        arena.participants().forEach(p -> {
            if (p.chosenTeam != null) {
                chosen.put(p.id, p.chosenTeam);
            }
        });
        return chosen;
    }

    /** Null clears the choice. Returns false when the choice would unbalance the teams or it is too late. */
    public boolean choose(ArenaInstance arena, Participant participant, Integer team) {
        if (!arena.state().isJoinable() || !config.get().matchmaking().getBoolean("teams.allow-selection", true)) {
            return false;
        }
        if (team != null && !balancer(arena).canChoose(choices(arena), participant.id, team)) {
            return false;
        }
        participant.chosenTeam = team;
        return true;
    }

    public long chosen(ArenaInstance arena, int team) {
        return arena.participants().stream().filter(p -> p.chosenTeam != null && p.chosenTeam == team).count();
    }

    public void assign(ArenaInstance arena) {
        List<UUID> players = arena.participants().stream().map(p -> p.id).toList();
        Map<UUID, Integer> teams = balancer(arena).balance(players, choices(arena), parties.apply(players), new Random());
        arena.teams().forEach(team -> team.members.clear());
        teams.forEach((id, index) -> {
            Participant participant = arena.participant(id);
            participant.team = index;
            arena.teams().get(index).members.add(participant);
        });
    }

    /** Dyed cap that shows the team colour on the player model. */
    public static ItemStack cap(GameTeam team) {
        ItemStack cap = new ItemStack(Material.LEATHER_HELMET);
        cap.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(Color.fromRGB(team.color.rgb())));
        return cap;
    }
}
