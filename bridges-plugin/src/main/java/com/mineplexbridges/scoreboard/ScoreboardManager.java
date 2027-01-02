package com.mineplexbridges.scoreboard;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.bridges.BridgeManager;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.game.DeathmatchManager;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.utilities.Formats;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Side bar, name colours and boss bar of every player. One shared timer updates everyone, and only lines whose text
 * changed are sent, so nothing flickers.
 */
public final class ScoreboardManager {

    private static final class Board {
        final Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        final Objective objective = scoreboard.registerNewObjective("bridges", Criteria.DUMMY, Component.empty());
        final List<Component> lines = new ArrayList<>();
        Component title = Component.empty();
        BossBar bar;
    }

    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final PlayerProfileManager profiles;
    private final BridgeManager bridges;
    private final DeathmatchManager deathmatch;
    private final Map<UUID, Board> boards = new HashMap<>();

    public ScoreboardManager(ConfigManager config, MessageService messages, ArenaManager arenas, PlayerProfileManager profiles, BridgeManager bridges,
                             DeathmatchManager deathmatch) {
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.profiles = profiles;
        this.bridges = bridges;
        this.deathmatch = deathmatch;
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            update(player);
        }
    }

    private void update(Player player) {
        PlayerProfile profile = profiles.get(player);
        ArenaInstance arena = arenas.of(player);
        boolean wanted = profile != null && config.get().scoreboards().getBoolean("scoreboards.enabled", true) && !profile.setting("scoreboard", "on").equals("off")
                && (arena != null || config.get().general().getBoolean("server.lobby-on-join", true));
        Board board = boards.get(player.getUniqueId());
        if (profile == null) {
            return;
        }
        if (board == null) {
            if (!wanted && arena == null) {
                return;
            }
            board = new Board();
            board.objective.numberFormat(NumberFormat.blank());
            boards.put(player.getUniqueId(), board);
            player.setScoreboard(board.scoreboard);
        }
        nameColors(player, arena, board);
        bossBar(player, arena, board);
        if (!wanted) {
            board.objective.setDisplaySlot(null);
            return;
        }
        if (board.objective.getDisplaySlot() == null) {
            board.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }
        Component title = messages.get(player, "scoreboard.title");
        if (!title.equals(board.title)) {
            board.title = title;
            board.objective.displayName(title);
        }
        show(board, lines(player, profile, arena));
    }

    private static String entry(int index) {
        return "line" + index;
    }

    private static void show(Board board, List<Component> lines) {
        for (int i = lines.size(); i < board.lines.size(); i++) {
            board.scoreboard.resetScores(entry(i));
        }
        while (board.lines.size() > lines.size()) {
            board.lines.remove(board.lines.size() - 1);
        }
        for (int i = 0; i < lines.size(); i++) {
            if (i < board.lines.size() && board.lines.get(i).equals(lines.get(i))) {
                continue;
            }
            var score = board.objective.getScore(entry(i));
            score.setScore(15 - i);
            score.customName(lines.get(i));
            if (i < board.lines.size()) {
                board.lines.set(i, lines.get(i));
            } else {
                board.lines.add(lines.get(i));
            }
        }
    }

    private static String boardName(ArenaInstance arena, Participant participant) {
        if (arena == null) {
            return "lobby";
        }
        return switch (arena.state()) {
            case WAITING, STARTING, RESETTING -> "waiting";
            default -> participant == null || !participant.isAlive() ? "spectator"
                    : arena.state() == GameState.PRE_GAME || arena.state() == GameState.BRIDGES_ACTIVATING ? "preparation" : "combat";
        };
    }

    private List<Component> lines(Player player, PlayerProfile profile, ArenaInstance arena) {
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        List<Component> lines = new ArrayList<>();
        for (String name : config.get().scoreboards().getStringList("scoreboards." + boardName(arena, participant))) {
            if (lines.size() >= 15) {
                break;
            }
            if (name.equals("blank")) {
                lines.add(Component.empty());
            } else if (name.equals("teams") && arena != null) {
                for (GameTeam team : arena.teams()) {
                    if (!team.members.isEmpty() && lines.size() < 15) {
                        lines.add(messages.get(player, team.alive() > 0 ? "scoreboard.team" : "scoreboard.team-out", "team", team.display(), "alive", team.alive(),
                                "total", team.members.size()));
                    }
                }
            } else {
                lines.add(line(player, profile, arena, participant, name));
            }
        }
        return lines;
    }

    private Component line(Player player, PlayerProfile profile, ArenaInstance arena, Participant participant, String name) {
        String key = "scoreboard." + name;
        String language = profile.language();
        return switch (name) {
            case "player" -> messages.get(player, key, "value", player.getName());
            case "level" -> messages.get(player, key, "value", config.get().levels().level(profile.experience()));
            case "coins" -> messages.get(player, key, "value", profile.coins());
            case "wins" -> messages.get(player, key, "value", profile.stat(Stat.WINS));
            case "kills" -> messages.get(player, key, "value", arena == null ? profile.stat(Stat.KILLS) : participant == null ? 0 : participant.stat(Stat.KILLS));
            case "assists" -> messages.get(player, key, "value", participant == null ? 0 : participant.stat(Stat.ASSISTS));
            case "kd" -> messages.get(player, key, "value", Formats.ratio(language, profile.stat(Stat.KILLS), profile.stat(Stat.DEATHS)));
            case "online" -> messages.get(player, key, "value", Bukkit.getOnlinePlayers().size());
            case "address" -> messages.get(player, key, "value", config.get().general().getString("server.address", ""));
            case "map" -> messages.get(player, key, "value", arena == null || arena.stage() == null ? "-" : arena.meta().displayName);
            case "players" -> messages.get(player, key, "value", arena == null ? 0 : arena.participants().size(), "max", arena == null ? 0 : arena.rules().maximumPlayers());
            case "kit" -> messages.get(player, key, "value", participant == null || participant.kit == null ? "-" : Text.of("kit." + participant.kit + ".name"));
            case "status" -> arena != null && arena.state() == GameState.STARTING ? messages.get(player, "scoreboard.status-starting", "seconds", arena.countdown.remaining())
                    : messages.get(player, "scoreboard.status-waiting", "missing", arena == null ? 0 : Math.max(0, arena.rules().minimumPlayers - arena.participants().size()));
            case "bridges_in", "time" -> messages.get(player, key, "value", arena == null ? "-" : Formats.clock(GameManager.remaining(arena)));
            case "spectating" -> messages.get(player, key, "value", arena == null ? 0 : arena.alive().size());
            default -> messages.get(player, key);
        };
    }

    /** Colours the names above heads and in the player list. */
    private void nameColors(Player viewer, ArenaInstance arena, Board board) {
        Map<String, Set<String>> wanted = new HashMap<>();
        if (arena != null && !arena.state().isJoinable()) {
            for (Participant participant : arena.participants()) {
                if (participant.team >= 0 && participant.isAlive()) {
                    wanted.computeIfAbsent("team" + participant.team, k -> new HashSet<>()).add(participant.name);
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            Team team = board.scoreboard.getTeam("team" + i);
            Set<String> names = wanted.getOrDefault("team" + i, Set.of());
            if (team == null) {
                if (names.isEmpty()) {
                    continue;
                }
                team = board.scoreboard.registerNewTeam("team" + i);
                team.setCanSeeFriendlyInvisibles(false);
            }
            if (names.isEmpty()) {
                if (!team.getEntries().isEmpty()) {
                    team.unregister();
                }
                continue;
            }
            NamedTextColor color = NamedTextColor.nearestTo(net.kyori.adventure.text.format.TextColor.color(arena.teams().get(i).color.rgb()));
            if (!team.hasColor() || !team.color().equals(color)) {
                team.color(color);
            }
            for (String old : team.getEntries()) {
                if (!names.contains(old)) {
                    team.removeEntry(old);
                }
            }
            for (String name : names) {
                if (!team.hasEntry(name)) {
                    team.addEntry(name);
                }
            }
        }
    }

    private void bossBar(Player player, ArenaInstance arena, Board board) {
        String key = null;
        float progress = 0;
        Object[] args = {};
        var bars = config.get().scoreboards();
        if (arena != null && arena.stage() != null) {
            GameTeam holder = deathmatch.objectiveHolder(arena);
            if (arena.state() == GameState.PRE_GAME && bars.getBoolean("bossbars.preparation", true)) {
                key = "bossbar.preparation";
                progress = (float) arena.countdown.progress();
                args = new Object[] {"time", Formats.clock(arena.countdown.remaining())};
            } else if (arena.state() == GameState.BRIDGES_ACTIVATING && bars.getBoolean("bossbars.bridges", true)) {
                key = "bossbar.bridges";
                progress = (float) bridges.progress(arena);
                args = new Object[] {"percent", Math.round(progress * 100)};
            } else if (arena.state().isCombat() && holder != null && deathmatch.objectiveProgress(arena) > 0 && bars.getBoolean("bossbars.objective", true)) {
                key = "bossbar.objective";
                progress = (float) deathmatch.objectiveProgress(arena);
                args = new Object[] {"team", holder.display()};
            } else if (arena.state() == GameState.BRIDGES_ACTIVE && GameManager.remaining(arena) <= 120 && bars.getBoolean("bossbars.deathmatch", true)) {
                key = "bossbar.deathmatch";
                progress = GameManager.remaining(arena) / 120f;
                args = new Object[] {"time", Formats.clock(GameManager.remaining(arena))};
            }
        }
        if (key == null) {
            if (board.bar != null) {
                player.hideBossBar(board.bar);
                board.bar = null;
            }
            return;
        }
        Component text = messages.get(player, key, args);
        progress = Math.max(0, Math.min(1, progress));
        if (board.bar == null) {
            board.bar = BossBar.bossBar(text, progress, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
            player.showBossBar(board.bar);
        } else {
            board.bar.name(text);
            board.bar.progress(progress);
        }
    }

    public void remove(Player player) {
        boards.remove(player.getUniqueId());
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Board board = boards.remove(player.getUniqueId());
            if (board != null) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                if (board.bar != null) {
                    player.hideBossBar(board.bar);
                }
            }
        }
    }
}
