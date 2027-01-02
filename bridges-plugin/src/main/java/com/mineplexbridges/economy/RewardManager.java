package com.mineplexbridges.economy;

import com.mineplexbridges.api.event.BridgesRewardEvent;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.progression.ProgressManager;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.storage.MatchRecord;
import com.mineplexbridges.storage.PlayerRepository;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Stores a finished match and hands out what the database confirmed. */
public final class RewardManager {

    /** Shown in the match result menu. */
    public record Result(String map, String mode, Text winner, boolean won, long kills, long deaths, long assists, long damage, long ores, long seconds,
                         long coins, long experience, boolean test, List<Line> ranking) { }

    public record Line(String player, long kills, long assists, Text team) { }

    private final ConfigManager config;
    private final PlayerRepository repository;
    private final PlayerProfileManager profiles;
    private final ProgressManager progress;
    private final MessageService messages;
    private final SchedulerAdapter scheduler;
    private final Map<UUID, Result> last = new HashMap<>();

    public RewardManager(ConfigManager config, PlayerRepository repository, PlayerProfileManager profiles, ProgressManager progress, MessageService messages,
                         SchedulerAdapter scheduler) {
        this.config = config;
        this.repository = repository;
        this.profiles = profiles;
        this.progress = progress;
        this.messages = messages;
        this.scheduler = scheduler;
    }

    public Result lastResult(UUID player) {
        return last.get(player);
    }

    public void forget(UUID player) {
        last.remove(player);
    }

    /** Called once, right after the arena entered ENDING. Test matches are shown but never stored or paid. */
    public void finish(ArenaInstance arena, String mapName) {
        long now = System.currentTimeMillis();
        List<MatchRecord.Participant> participants = new ArrayList<>();
        Map<UUID, Map<Stat, Long>> gained = new HashMap<>();
        Text winner = arena.winner < 0 ? Text.of("game.draw") : arena.teams().get(arena.winner).display();
        List<Line> ranking = arena.participants().stream().sorted(java.util.Comparator.comparingLong((Participant p) -> -p.stat(Stat.KILLS)).thenComparingLong(p -> -p.stat(Stat.ASSISTS)))
                .limit(10).map(p -> new Line(p.name, p.stat(Stat.KILLS), p.stat(Stat.ASSISTS), teamName(arena, p))).toList();
        for (Participant p : arena.participants()) {
            if (p.team < 0 || p.bot) {
                continue;
            }
            boolean won = p.team == arena.winner && !p.quit;
            long seconds = Math.max(0, (now - arena.startedAt) / 1000);
            Map<Stat, Long> stats = new EnumMap<>(Stat.class);
            stats.putAll(p.stats());
            stats.put(Stat.MATCHES, 1L);
            stats.put(won ? Stat.WINS : Stat.LOSSES, 1L);
            stats.put(Stat.PLAYTIME, p.quit ? p.playedMillis / 1000 : seconds);
            gained.put(p.id, stats);
            // Leaving while still alive forfeits every reward of this match.
            participants.add(new MatchRecord.Participant(p.id, p.team, p.kit, won, (int) p.stat(Stat.KILLS), (int) p.stat(Stat.DEATHS), (int) p.stat(Stat.ASSISTS),
                    p.quit ? 0 : seconds, stats));
            last.put(p.id, new Result(mapName, arena.rules().id, winner, won, p.stat(Stat.KILLS), p.stat(Stat.DEATHS), p.stat(Stat.ASSISTS), p.stat(Stat.DAMAGE_DEALT),
                    p.stat(Stat.ORES_MINED), seconds, 0, 0, arena.test, ranking));
        }
        if (arena.test) {
            arena.participants().forEach(p -> summary(p.id));
            return;
        }
        MatchRecord record = new MatchRecord(arena.matchId, arena.id(), arena.meta().id, arena.rules().id, arena.startedAt, now, arena.winner, participants, List.copyOf(arena.events));
        RewardRules rules = config.get().rewardRules(arena.rules().rewardMultiplier);
        scheduler.sync(repository.finishMatch(record, rules, config.get().levels(), ProgressManager.today().toString()), payouts -> payouts.forEach((id, payout) -> {
            Result old = last.get(id);
            last.put(id, new Result(old.map(), old.mode(), old.winner(), old.won(), old.kills(), old.deaths(), old.assists(), old.damage(), old.ores(), old.seconds(),
                    payout.coins(), payout.experience(), false, old.ranking()));
            PlayerProfile profile = profiles.get(id);
            Player player = Bukkit.getPlayer(id);
            if (profile != null) {
                profile.add(gained.get(id));
                profile.coins(payout.newCoins());
                int before = config.get().levels().level(profile.experience());
                profile.experience(payout.newExperience());
                int after = config.get().levels().level(payout.newExperience());
                summary(id);
                if (player != null && payout.firstWin()) {
                    messages.send(player, "economy.first-win");
                }
                if (player != null && after > before) {
                    messages.send(player, "economy.level-up", "level", after);
                }
                progress.matchFinished(profile, gained.get(id), payout.experience(), player);
            }
            new BridgesRewardEvent(id, record.matchId(), payout.coins(), payout.experience()).callEvent();
            if (player == null) {
                last.remove(id);
            }
        }), error -> arena.audience().forEach(player -> messages.send(player, "error.save-failed")));
    }

    private static Text teamName(ArenaInstance arena, Participant p) {
        GameTeam team = arena.team(p);
        return team == null ? Text.of("game.draw") : team.display();
    }

    private void summary(UUID id) {
        Player player = Bukkit.getPlayer(id);
        Result r = last.get(id);
        if (player != null && r != null) {
            messages.send(player, r.test() ? "game.summary-test" : "game.summary", "winner", r.winner(), "kills", r.kills(), "assists", r.assists(),
                    "coins", r.coins(), "xp", r.experience());
        }
    }
}
