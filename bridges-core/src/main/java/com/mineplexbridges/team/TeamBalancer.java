package com.mineplexbridges.team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Assigns players to teams. Parties stay together when they fit, chosen teams are respected while they do not
 * unbalance the match, and everyone else fills the smallest team.
 */
public final class TeamBalancer {

    private final int teams;
    private final int capacity;
    private final int maxDifference;
    private final boolean splitParties;

    public TeamBalancer(int teams, int capacity, int maxDifference, boolean splitParties) {
        if (teams < 2 || capacity < 1) {
            throw new IllegalArgumentException("Need at least two teams with one player each");
        }
        this.teams = teams;
        this.capacity = capacity;
        this.maxDifference = Math.max(1, maxDifference);
        this.splitParties = splitParties;
    }

    /** A player may only pick a team that would not end up more than the allowed difference ahead of the smallest one. */
    public boolean canChoose(Map<UUID, Integer> current, UUID player, int team) {
        int[] sizes = sizes(current, player);
        int smallest = capacity;
        for (int size : sizes) {
            smallest = Math.min(smallest, size);
        }
        return team >= 0 && team < teams && sizes[team] < capacity && sizes[team] + 1 - smallest <= maxDifference;
    }

    private int[] sizes(Map<UUID, Integer> assignment, UUID ignored) {
        int[] sizes = new int[teams];
        assignment.forEach((id, team) -> {
            if (!id.equals(ignored) && team >= 0 && team < teams) {
                sizes[team]++;
            }
        });
        return sizes;
    }

    public Map<UUID, Integer> balance(Collection<UUID> players, Map<UUID, Integer> chosen, Collection<Set<UUID>> parties, Random random) {
        if (players.size() > teams * capacity) {
            throw new IllegalArgumentException("Too many players for " + teams + " teams of " + capacity);
        }
        Map<UUID, List<UUID>> groupOf = new HashMap<>();
        List<List<UUID>> groups = new ArrayList<>();
        for (Set<UUID> party : parties) {
            List<UUID> members = players.stream().filter(p -> party.contains(p) && !groupOf.containsKey(p)).toList();
            for (int from = 0; from < members.size(); from += capacity) {
                List<UUID> group = members.subList(from, Math.min(members.size(), from + capacity));
                groups.add(group);
                group.forEach(p -> groupOf.put(p, group));
            }
        }
        for (UUID player : players) {
            if (!groupOf.containsKey(player)) {
                groups.add(List.of(player));
            }
        }
        Collections.shuffle(groups, random);
        groups.sort(Comparator.comparingInt((List<UUID> g) -> -g.size()).thenComparingInt(g -> chosen.containsKey(g.get(0)) ? 0 : 1));

        int limit = Math.min(capacity, (int) Math.ceil(players.size() / (double) teams) + maxDifference - 1);
        List<List<UUID>> result = new ArrayList<>();
        for (int i = 0; i < teams; i++) {
            result.add(new ArrayList<>());
        }
        List<UUID> leftovers = new ArrayList<>();
        for (List<UUID> group : groups) {
            Integer wanted = group.stream().map(chosen::get).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            int target = wanted != null && wanted < teams && result.get(wanted).size() + group.size() <= Math.max(limit, group.size())
                    && result.get(wanted).size() + group.size() <= capacity ? wanted : smallest(result);
            if (result.get(target).size() + group.size() <= capacity) {
                result.get(target).addAll(group);
            } else {
                leftovers.addAll(group);
            }
        }
        for (UUID player : leftovers) {
            result.get(smallest(result)).add(player);
        }
        level(result, groupOf);
        Map<UUID, Integer> assignment = new LinkedHashMap<>();
        for (int team = 0; team < teams; team++) {
            for (UUID player : result.get(team)) {
                assignment.put(player, team);
            }
        }
        return assignment;
    }

    /** Moves solo players, and party members when splitting is allowed, from the largest to the smallest team. */
    private void level(List<List<UUID>> teamsList, Map<UUID, List<UUID>> groupOf) {
        for (int guard = 0; guard < 200; guard++) {
            List<UUID> smallest = teamsList.get(smallest(teamsList));
            List<UUID> largest = Collections.max(teamsList, Comparator.comparingInt(List::size));
            boolean emptyTeam = smallest.isEmpty() && largest.size() > 1;
            if (largest.size() - smallest.size() <= maxDifference && !emptyTeam) {
                return;
            }
            UUID moved = null;
            for (UUID candidate : largest) {
                if (groupOf.getOrDefault(candidate, List.of()).size() <= 1) {
                    moved = candidate;
                }
            }
            if (moved == null && (splitParties || emptyTeam && teamsList.stream().filter(t -> !t.isEmpty()).count() < 2)) {
                moved = largest.get(largest.size() - 1);
            }
            if (moved == null) {
                return;
            }
            largest.remove(moved);
            smallest.add(moved);
        }
    }

    private static int smallest(List<List<UUID>> teams) {
        int best = 0;
        for (int i = 1; i < teams.size(); i++) {
            if (teams.get(i).size() < teams.get(best).size()) {
                best = i;
            }
        }
        return best;
    }
}
