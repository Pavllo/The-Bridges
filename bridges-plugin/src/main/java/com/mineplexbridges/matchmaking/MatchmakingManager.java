package com.mineplexbridges.matchmaking;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Quick join, and a waiting line for when every fitting arena is busy. */
public final class MatchmakingManager {

    private record Waiting(String mode, long since) { }

    private final ConfigManager config;
    private final ArenaManager arenas;
    private final GameManager games;
    private final PartyManager parties;
    private final PlayerProfileManager profiles;
    private final MessageService messages;
    /** In order of arrival, so whoever waits longest is placed first. */
    private final Map<UUID, Waiting> queue = new LinkedHashMap<>();
    private int seconds;

    public MatchmakingManager(ConfigManager config, ArenaManager arenas, GameManager games, PartyManager parties, PlayerProfileManager profiles, MessageService messages) {
        this.config = config;
        this.arenas = arenas;
        this.games = games;
        this.parties = parties;
        this.profiles = profiles;
        this.messages = messages;
    }

    private double skill(UUID id) {
        PlayerProfile profile = profiles.get(id);
        return profile == null || profile.stat(Stat.MATCHES) == 0 ? 0.5 : profile.stat(Stat.WINS) / (double) profile.stat(Stat.MATCHES);
    }

    private ArenaCandidate candidate(ArenaInstance arena) {
        return new ArenaCandidate(arena.id(), arena.rules().id, arena.participants().size(), arena.rules().minimumPlayers, arena.rules().maximumPlayers(),
                arena.isJoinable(), arena.participants().stream().mapToDouble(p -> skill(p.id)).average().orElse(0.5));
    }

    /** Mode null means any mode, starting with the default one. */
    public void play(Player player, String mode) {
        if (arenas.fighter(player) != null) {
            messages.send(player, "error.already-playing");
            return;
        }
        PartyManager.Party party = parties.of(player.getUniqueId());
        if (party != null && !party.leader().equals(player.getUniqueId())) {
            messages.send(player, "party.leader-decides");
            return;
        }
        if (mode != null && !config.get().modes().containsKey(mode)) {
            messages.send(player, "error.unknown-mode", "mode", mode);
            return;
        }
        if (!place(player, mode)) {
            queue.put(player.getUniqueId(), new Waiting(mode, System.currentTimeMillis()));
            messages.send(player, "queue.joined", "mode", mode == null ? Text.of("npc.quick_play") : Text.of("mode." + mode + ".name"));
        }
    }

    private boolean place(Player player, String mode) {
        List<Player> group = parties.group(player).stream().filter(member -> arenas.fighter(member) == null).toList();
        ArenaSelector selector = new ArenaSelector(config.get().matchmaking().getBoolean("matchmaking.skill-based", false));
        List<ArenaCandidate> candidates = arenas.all().stream().filter(arena -> arena != arenas.of(player)).map(this::candidate).toList();
        String preferred = mode != null ? mode : config.get().defaultMode().id;
        double skill = skill(player.getUniqueId());
        var chosen = selector.select(candidates, preferred, group.size(), skill);
        if (mode == null && (chosen.isEmpty() || chosen.get().players() == 0)) {
            // Quick play prefers an arena with people in it over an empty one of the default mode.
            var busy = selector.select(candidates.stream().filter(c -> c.players() > 0).toList(), null, group.size(), skill);
            chosen = busy.isPresent() ? busy : chosen.isPresent() ? chosen : selector.select(candidates, null, group.size(), skill);
        }
        if (chosen.isEmpty()) {
            return false;
        }
        ArenaInstance arena = arenas.get(chosen.get().id());
        for (Player member : group) {
            queue.remove(member.getUniqueId());
            games.join(member, arena);
        }
        return true;
    }

    public void join(Player player, ArenaInstance arena) {
        queue.remove(player.getUniqueId());
        List<Player> group = parties.group(player);
        if (arena.isJoinable() && arena.rules().maximumPlayers() - arena.participants().size() < group.size()) {
            messages.send(player, "error.arena-full");
            return;
        }
        for (Player member : group) {
            switch (games.join(member, arena)) {
                case NOT_JOINABLE -> messages.send(member, "error.arena-closed");
                case FULL -> messages.send(member, "error.arena-full");
                case ALREADY_PLAYING -> messages.send(member, "error.already-playing");
                case JOINED -> { }
            }
        }
    }

    public void tick() {
        if (++seconds % Math.max(1, config.get().matchmaking().getInt("matchmaking.queue-check-seconds", 5)) != 0) {
            return;
        }
        for (Map.Entry<UUID, Waiting> entry : List.copyOf(queue.entrySet())) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || arenas.of(player) != null) {
                queue.remove(entry.getKey());
            } else if (!place(player, entry.getValue().mode())) {
                messages.actionBar(player, "queue.waiting", "seconds", (System.currentTimeMillis() - entry.getValue().since()) / 1000);
            }
        }
    }

    /** Watching a match gives up a place in the queue. */
    public void spectate(Player player, ArenaInstance arena) {
        if (!games.spectate(player, arena)) {
            messages.send(player, arenas.fighter(player) != null ? "error.not-now" : "spectator.over", "arena", arena.id());
        } else if (cancel(player.getUniqueId())) {
            messages.send(player, "queue.left");
        }
    }

    public boolean cancel(UUID player) {
        return queue.remove(player) != null;
    }

    public int waiting() {
        return queue.size();
    }
}
