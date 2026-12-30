package com.mineplexbridges.command;

import com.mineplexbridges.admin.AuditLog;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.ArenaResetService;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.KitDefinition;
import com.mineplexbridges.economy.RewardRules;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.integration.IntegrationManager;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.loot.LootManager;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.maps.StructurePaster;
import com.mineplexbridges.matchmaking.MatchmakingManager;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.storage.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Tools for trying out an arena. Everything that changes a match marks it as a test, and test matches never store
 * statistics or pay rewards.
 */
public final class DebugCommand {

    public static final List<String> NAMES = List.of("status", "skipphase", "settime", "activatebridges", "validate", "resources", "performance", "event", "kit", "rewards", "reset");

    public record Services(ConfigManager config, MessageService messages, ArenaManager arenas, GameManager games, MapService maps, ArenaResetService resets, StructurePaster paster,
                           KitManager kits, LootManager loot, MatchmakingManager matchmaking, DatabaseManager database, SchedulerAdapter scheduler, IntegrationManager integrations,
                           AuditLog audit, String version) { }

    private final Services s;
    private final MessageService messages;

    public DebugCommand(Services services) {
        this.s = services;
        this.messages = services.messages();
    }

    /** Overview for administrators, also available as /bridges status. */
    public void status(CommandSender sender) {
        long playing = s.arenas().all().stream().filter(a -> a.state().isPlaying()).count();
        messages.send(sender, "admin.status", "version", s.version(), "server", Bukkit.getName() + " " + Bukkit.getMinecraftVersion(), "arenas", s.arenas().all().size(),
                "playing", playing, "queue", s.matchmaking().waiting(), "online", Bukkit.getOnlinePlayers().size(), "storage", s.database().isSqlite() ? "SQLite" : "MySQL / MariaDB",
                "plugins", s.integrations().states().entrySet().stream().filter(e -> !e.getValue().equals("-")).map(e -> e.getKey() + " " + e.getValue())
                        .collect(Collectors.joining(", ", "", "")).transform(text -> text.isEmpty() ? "-" : text));
    }

    /** The arena named last, or the one the administrator is in. */
    private ArenaInstance arena(CommandSender sender, String[] args, int index) {
        ArenaInstance arena = args.length > index ? s.arenas().get(args[index].toLowerCase(Locale.ROOT)) : sender instanceof Player player ? s.arenas().of(player) : null;
        if (arena == null) {
            messages.send(sender, args.length > index ? "error.unknown-arena" : "admin.debug.no-arena", "arena", args.length > index ? args[index] : "");
        }
        return arena;
    }

    public void run(CommandSender sender, String[] args) {
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "performance" -> performance(sender);
            case "kit" -> kit(sender, args);
            case "rewards" -> rewards(sender, args);
            case "status", "skipphase", "activatebridges", "validate", "resources", "reset" -> {
                ArenaInstance arena = arena(sender, args, 1);
                if (arena != null) {
                    onArena(sender, action, arena);
                }
            }
            case "settime", "event" -> {
                ArenaInstance arena = args.length < 2 ? null : arena(sender, args, 2);
                if (args.length < 2) {
                    usage(sender, action);
                } else if (arena != null) {
                    if (action.equals("settime")) {
                        setTime(sender, arena, args[1]);
                    } else {
                        event(sender, arena, args[1].toLowerCase(Locale.ROOT));
                    }
                }
            }
            default -> messages.send(sender, "error.usage", "usage", "/bridges debug (" + String.join("|", NAMES) + ")");
        }
    }

    private void usage(CommandSender sender, String action) {
        messages.send(sender, "error.usage", "usage", "/bridges debug " + (action.equals("settime") ? "settime (seconds) [arena]" : "event (loot|deathmatch|end) [arena]"));
    }

    private void changed(CommandSender sender, ArenaInstance arena, String what) {
        arena.test = true;
        s.audit().write(sender, "debug " + what + " " + arena.id());
        messages.send(sender, "admin.debug.done", "arena", arena.id(), "state", state(arena));
    }

    private static Text state(ArenaInstance arena) {
        return Text.of("state." + arena.state().name().toLowerCase(Locale.ROOT));
    }

    private void onArena(CommandSender sender, String action, ArenaInstance arena) {
        switch (action) {
            case "status" -> messages.send(sender, "admin.debug.status", "arena", arena.id(), "state", state(arena), "time", com.mineplexbridges.utilities.Formats.clock(GameManager.remaining(arena)),
                    "players", arena.participants().size(), "alive", arena.alive().size(), "spectators", arena.spectators().size(),
                    "world", arena.stage() == null ? "-" : arena.stage().world().getName(), "map", arena.stage() == null ? "-" : arena.meta().displayName,
                    "blocks", arena.placed.size(), "bridge", arena.bridgeBlocks.size(), "test", Text.of(arena.test ? "word.yes" : "word.no"));
            case "skipphase" -> {
                if (s.games().skipPhase(arena)) {
                    changed(sender, arena, "skipphase");
                } else {
                    messages.send(sender, "admin.debug.impossible", "state", state(arena));
                }
            }
            case "activatebridges" -> {
                if (arena.state() == GameState.PRE_GAME && s.games().activateBridges(arena)) {
                    changed(sender, arena, "activatebridges");
                } else {
                    messages.send(sender, "admin.debug.impossible", "state", state(arena));
                }
            }
            case "reset" -> {
                if (arena.state() == GameState.RESETTING) {
                    messages.send(sender, "admin.debug.impossible", "state", state(arena));
                } else {
                    s.audit().write(sender, "debug reset " + arena.id());
                    s.games().reset(arena);
                    messages.send(sender, "admin.arena.reset", "arena", arena.id());
                }
            }
            case "validate" -> {
                if (arena.stage() == null) {
                    messages.send(sender, "admin.arena.busy", "arena", arena.id());
                    return;
                }
                s.scheduler().sync(s.scheduler().async(() -> s.maps().validate(arena.stage().map())), problems -> {
                    messages.send(sender, problems.isEmpty() ? "admin.arena.valid" : "admin.arena.invalid", "arena", arena.id());
                    problems.forEach(problem -> messages.send(sender, "admin.line", "text", problem));
                });
            }
            case "resources" -> {
                if (arena.stage() == null || arena.meta().resources.isEmpty()) {
                    messages.send(sender, "admin.debug.no-resources");
                    return;
                }
                messages.send(sender, "admin.debug.resources", "map", arena.meta().displayName);
                arena.meta().resources.forEach((team, ores) -> messages.send(sender, "admin.debug.resources-line", "team", team < arena.teams().size() ? arena.teams().get(team).display()
                        : String.valueOf(team), "ores", ores.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "))));
            }
            default -> throw new IllegalArgumentException(action);
        }
    }

    private void setTime(CommandSender sender, ArenaInstance arena, String text) {
        int seconds;
        try {
            seconds = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            seconds = -1;
        }
        if (seconds < 1 || seconds > 36_000) {
            usage(sender, "settime");
            return;
        }
        switch (arena.state()) {
            case STARTING, PRE_GAME, ENDING -> arena.countdown.set(seconds);
            case BRIDGES_ACTIVE -> arena.elapsed = Math.max(0, arena.rules().deathmatchAfter - seconds);
            case DEATHMATCH -> arena.elapsed = Math.max(0, arena.rules().matchLimit - seconds);
            case WAITING, BRIDGES_ACTIVATING, RESETTING -> {
                messages.send(sender, "admin.debug.impossible", "state", state(arena));
                return;
            }
        }
        changed(sender, arena, "settime " + seconds);
    }

    private void event(CommandSender sender, ArenaInstance arena, String name) {
        boolean fighting = arena.state().isCombat();
        switch (name) {
            case "loot" -> {
                if (fighting) {
                    s.loot().fill(arena);
                    changed(sender, arena, "event loot");
                    return;
                }
            }
            case "deathmatch" -> {
                if (arena.state() == GameState.BRIDGES_ACTIVE) {
                    s.games().skipPhase(arena);
                    changed(sender, arena, "event deathmatch");
                    return;
                }
            }
            case "end" -> {
                if (arena.state().isPlaying() && !arena.livingTeams().isEmpty()) {
                    arena.test = true;
                    s.games().end(arena, arena.livingTeams().get(0).index);
                    changed(sender, arena, "event end");
                    return;
                }
            }
            default -> {
                usage(sender, "event");
                return;
            }
        }
        messages.send(sender, "admin.debug.impossible", "state", state(arena));
    }

    /** Hands out the equipment of a kit outside of a match. */
    private void kit(CommandSender sender, String[] args) {
        KitDefinition kit = args.length < 2 ? null : s.kits().get(args[1].toLowerCase(Locale.ROOT));
        if (!(sender instanceof Player player)) {
            messages.send(sender, "error.players-only");
        } else if (kit == null) {
            messages.send(sender, "error.usage", "usage", "/bridges debug kit (" + String.join("|", s.config().get().kits().keySet()) + ")");
        } else if (s.arenas().fighter(player) != null) {
            messages.send(sender, "error.not-now");
        } else {
            s.audit().write(sender, "debug kit " + kit.id);
            s.kits().startingItems(kit).forEach(item -> player.getInventory().addItem(item));
            s.kits().abilityItems(player, kit).forEach(item -> player.getInventory().addItem(item));
            messages.send(sender, "admin.debug.kit", "kit", Text.of("kit." + kit.id + ".name"));
        }
    }

    /** Calculates a payout without touching any profile. */
    private void rewards(CommandSender sender, String[] args) {
        int kills = 5;
        int assists = 2;
        try {
            kills = args.length > 1 ? Integer.parseInt(args[1]) : kills;
            assists = args.length > 2 ? Integer.parseInt(args[2]) : assists;
        } catch (NumberFormatException e) {
            messages.send(sender, "error.usage", "usage", "/bridges debug rewards [kills] [assists]");
            return;
        }
        for (var mode : s.config().get().modes().values()) {
            RewardRules rules = s.config().get().rewardRules(mode.rewardMultiplier);
            var win = rules.calculate(true, kills, assists, false, 600);
            var loss = rules.calculate(false, kills, assists, false, 600);
            messages.send(sender, "admin.debug.rewards", "mode", Text.of("mode." + mode.id + ".name"), "kills", kills, "assists", assists, "win", win.coins(), "loss", loss.coins(), "xp", win.xp());
        }
    }

    private void performance(CommandSender sender) {
        Runtime runtime = Runtime.getRuntime();
        double[] tps = Bukkit.getTPS();
        int entities = 0;
        int chunks = 0;
        for (World world : Bukkit.getWorlds()) {
            entities += world.getEntityCount();
            chunks += world.getChunkCount();
        }
        DatabaseManager.Metrics db = s.database().metrics();
        messages.send(sender, "admin.debug.performance", "tps", String.format(Locale.ROOT, "%.2f", Math.min(20, tps[0])), "mspt", String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime()),
                "heap", (runtime.totalMemory() - runtime.freeMemory()) / 1_048_576, "max", runtime.maxMemory() / 1_048_576, "entities", entities, "chunks", chunks,
                "tasks", s.scheduler().pendingTasks(), "generation", s.maps().lastGenerationMillis(), "reset", s.resets().lastResetMillis(), "world", s.resets().lastWorldMillis(),
                "db", String.format(Locale.ROOT, "%.2f", db.averageMillis()), "worst", String.format(Locale.ROOT, "%.1f", db.worstMillis()), "operations", db.operations(),
                "queued", db.queued(), "maps", s.maps().cached(), "paste", s.paster().queued());
    }

    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return NAMES;
        }
        List<String> arenaIds = s.arenas().all().stream().map(ArenaInstance::id).toList();
        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "settime" -> args.length == 2 ? Arrays.asList("5", "30", "60") : args.length == 3 ? arenaIds : List.of();
            case "event" -> args.length == 2 ? List.of("loot", "deathmatch", "end") : args.length == 3 ? arenaIds : List.of();
            case "kit" -> args.length == 2 ? List.copyOf(s.config().get().kits().keySet()) : List.of();
            case "performance", "rewards" -> List.of();
            default -> args.length == 2 ? arenaIds : List.of();
        };
    }
}
