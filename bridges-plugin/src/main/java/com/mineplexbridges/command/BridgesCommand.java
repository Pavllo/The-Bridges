package com.mineplexbridges.command;

import com.mineplexbridges.bots.BotManager;
import com.mineplexbridges.admin.ArenaEditor;
import com.mineplexbridges.admin.AuditLog;
import com.mineplexbridges.admin.MapAdmin;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.generator.lobby.LobbyGenerator;
import com.mineplexbridges.gui.AdminMenus;
import com.mineplexbridges.gui.PlayerMenus;
import com.mineplexbridges.integration.IntegrationManager;
import com.mineplexbridges.integration.WorldEditHook;
import com.mineplexbridges.lobby.LobbyManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.matchmaking.MatchmakingManager;
import com.mineplexbridges.matchmaking.PartyManager;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.statistics.LeaderboardService;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.storage.PlayerRepository;
import com.mineplexbridges.team.TeamColor;
import com.mineplexbridges.utilities.Formats;
import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** The /bridges command. Every subcommand is one entry with its permission, argument check and completion. */
public final class BridgesCommand implements TabExecutor {

    public record Services(ConfigManager config, MessageService messages, ArenaManager arenas, GameManager games, MatchmakingManager matchmaking, PartyManager parties,
                           PlayerProfileManager profiles, PlayerRepository repository, EconomyManager economy, PlayerMenus menus, AdminMenus adminMenus, ArenaActions actions,
                           ArenaEditor editor, MapService maps, MapAdmin mapAdmin, LobbyManager lobby, SchedulerAdapter scheduler, IntegrationManager integrations, AuditLog audit,
                           DebugCommand debug, BotManager bots, Consumer<CommandSender> reload, Consumer<Player> hub) { }

    private interface Suggestions extends BiFunction<CommandSender, String[], List<String>> { }

    private record Sub(String permission, boolean playerOnly, int arguments, String usage, BiConsumer<CommandSender, String[]> run, Suggestions suggest) { }

    private record Pending(Runnable action, long expires) { }

    private static final UUID CONSOLE = new UUID(0, 0);
    private static final long CONFIRM_MILLIS = 30_000;
    private static final long MAX_COINS = 1_000_000_000L;

    private final Services s;
    private final MessageService messages;
    private final Map<String, Sub> commands = new LinkedHashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    /** The arena an administrator is setting up. */
    private final Map<UUID, String> editing = new HashMap<>();

    public BridgesCommand(Services services) {
        this.s = services;
        this.messages = services.messages();
        playerCommands();
        adminCommands();
        arenaCommands();
        mapCommands();
    }

    // ---------------------------------------------------------------- registration

    private void add(String name, String permission, int arguments, String usage, BiConsumer<CommandSender, String[]> run, Suggestions suggest) {
        commands.put(name, new Sub(permission, false, arguments, usage, run, suggest));
    }

    private void player(String name, String permission, int arguments, String usage, BiConsumer<Player, String[]> run, Suggestions suggest) {
        commands.put(name, new Sub(permission, true, arguments, usage, (sender, args) -> run.accept((Player) sender, args), suggest));
    }

    private static final Suggestions NONE = (sender, args) -> List.of();

    private Suggestions arenaNames() {
        return (sender, args) -> args.length == 1 ? s.arenas().all().stream().map(ArenaInstance::id).toList() : List.of();
    }

    private Suggestions first(java.util.function.Supplier<List<String>> values) {
        return (sender, args) -> args.length == 1 ? values.get() : List.of();
    }

    private static List<String> online() {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
    }

    private void playerCommands() {
        player("play", "bridges.play", 0, "[mode]", (player, args) -> s.matchmaking().play(player, args.length == 0 ? null : args[0].toLowerCase(Locale.ROOT)),
                first(() -> s.config().get().modes().values().stream().filter(m -> m.enabled).map(m -> m.id).toList()));
        player("join", "bridges.play", 1, "(arena)", (player, args) -> withArena(player, args[0], arena -> s.matchmaking().join(player, arena)), arenaNames());
        player("spectate", "bridges.play", 0, "[arena]", (player, args) -> {
            if (args.length == 0) {
                s.menus().spectate(player, 0);
            } else {
                withArena(player, args[0], arena -> s.matchmaking().spectate(player, arena));
            }
        }, first(() -> s.games().watchable().stream().map(ArenaInstance::id).toList()));
        player("leave", "bridges.play", 0, "", (player, args) -> {
            if (s.matchmaking().cancel(player.getUniqueId())) {
                messages.send(player, "queue.left");
            } else if (!s.games().leave(player)) {
                messages.send(player, "error.not-playing");
            }
        }, NONE);
        player("rejoin", "bridges.play", 0, "", (player, args) -> {
            if (!s.games().reconnect(player)) {
                messages.send(player, "error.no-rejoin");
            }
        }, NONE);
        player("menu", "bridges.play", 0, "", (player, args) -> s.menus().main(player), NONE);
        player("kit", "bridges.kits", 0, "", (player, args) -> s.menus().kits(player, 0), NONE);
        player("shop", "bridges.kits", 0, "", (player, args) -> s.menus().shop(player), NONE);
        player("cosmetics", "bridges.cosmetics", 0, "", (player, args) -> s.menus().cosmetics(player), NONE);
        add("stats", "bridges.stats", 0, "[player]", this::stats, first(BridgesCommand::online));
        add("top", "bridges.stats", 0, "[category]", this::top, first(() -> LeaderboardService.CATEGORIES));
        player("balance", "bridges.stats", 0, "", (player, args) -> messages.send(player, "economy.balance", "amount", s.economy().balance(player.getUniqueId())), NONE);
        player("quests", "bridges.stats", 0, "", (player, args) -> s.menus().quests(player, "DAILY"), NONE);
        player("achievements", "bridges.stats", 0, "", (player, args) -> s.menus().achievements(player, 0), NONE);
        player("lang", "bridges.play", 0, "[hr|en]", (player, args) -> {
            if (args.length == 0) {
                s.menus().language(player);
            } else if (MessageService.LANGUAGES.contains(args[0].toLowerCase(Locale.ROOT))) {
                s.menus().setLanguage(player, args[0].toLowerCase(Locale.ROOT));
            } else {
                messages.send(player, "error.usage", "usage", "/bridges lang hr|en");
            }
        }, first(() -> MessageService.LANGUAGES));
        player("settings", "bridges.play", 0, "", (player, args) -> s.menus().settings(player), NONE);
        player("hub", "bridges.play", 0, "", (player, args) -> s.hub().accept(player), NONE);
        player("party", "bridges.play", 0, "[invite|accept|leave|kick|chat] [player]", this::party, (sender, args) -> args.length == 1
                ? List.of("invite", "accept", "leave", "kick", "chat") : args.length == 2 && List.of("invite", "accept", "kick").contains(args[0].toLowerCase(Locale.ROOT)) ? online() : List.of());
        add("confirm", "bridges.play", 0, "", (sender, args) -> {
            Pending waiting = pending.remove(id(sender));
            if (waiting == null || waiting.expires() < System.currentTimeMillis()) {
                messages.send(sender, "error.nothing-to-confirm");
            } else {
                waiting.action().run();
            }
        }, NONE);
        add("help", "bridges.play", 0, "", (sender, args) -> help(sender), NONE);
    }

    private void adminCommands() {
        player("admin", "bridges.admin", 0, "", (player, args) -> s.adminMenus().main(player), NONE);
        add("reload", "bridges.admin.reload", 0, "", (sender, args) -> {
            s.audit().write(sender, "reload");
            s.reload().accept(sender);
        }, NONE);
        add("status", "bridges.admin", 0, "", (sender, args) -> s.debug().status(sender), NONE);
        add("coins", "bridges.admin.economy", 3, "(give|take|set) (player) (amount)", this::coins,
                (sender, args) -> args.length == 1 ? List.of("give", "take", "set") : args.length == 2 ? online() : args.length == 3 ? List.of("100", "500", "1000") : List.of());
        add("start", "bridges.admin.match", 0, "[arena|mode]", this::start, first(() -> {
            List<String> names = new ArrayList<>(s.arenas().all().stream().map(ArenaInstance::id).toList());
            names.addAll(s.config().get().modes().values().stream().filter(m -> m.enabled).map(m -> m.id).toList());
            return names;
        }));
        add("dropbridges", "bridges.admin.match", 0, "[arena]", (sender, args) -> {
            ArenaInstance arena = current(sender, args, 0);
            if (arena != null) {
                s.actions().run(sender, "dropbridges", arena);
            }
        }, arenaNames());
        add("bot", "bridges.admin.bots", 1, BOT_USAGE, this::bot, (sender, args) -> switch (args.length) {
            case 1 -> List.of("add", "fill", "remove");
            case 2 -> args[0].equalsIgnoreCase("add") ? List.of("1", "3", "5", "10") : List.of("easy", "normal");
            case 3 -> List.of("easy", "normal");
            default -> List.of();
        });
        add("debug", "bridges.admin.debug", 0, "[" + String.join("|", DebugCommand.NAMES) + "]", (sender, args) -> s.debug().run(sender, args), s.debug()::suggest);
        add("lobby", "bridges.admin.map", 1, "(setspawn|setnpc|generate|paste) [name]", this::lobby, (sender, args) -> args.length == 1
                ? List.of("setspawn", "setnpc", "generate", "paste") : args.length == 2 && (args[0].equals("generate") || args[0].equals("paste")) ? LobbyGenerator.ids()
                : args.length == 2 && args[0].equals("setnpc") ? LobbyGenerator.POINTS : List.of());
    }

    /** The named arena, or the one the sender is in. */
    private ArenaInstance current(CommandSender sender, String[] args, int index) {
        ArenaInstance arena = args.length > index ? s.arenas().get(args[index].toLowerCase(Locale.ROOT)) : sender instanceof Player player ? s.arenas().of(player) : null;
        if (arena == null) {
            messages.send(sender, args.length > index ? "error.unknown-arena" : "admin.debug.no-arena", "arena", args.length > index ? args[index] : "");
        }
        return arena;
    }

    /** Starts without waiting for the queue or for enough players. Outside of an arena it joins a free one first. */
    private void start(CommandSender sender, String[] args) {
        Player player = sender instanceof Player p ? p : null;
        ArenaInstance arena = args.length == 0 && player != null ? s.arenas().of(player) : null;
        if (arena == null) {
            String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : s.config().get().general().getString("general.default-mode", "classic");
            arena = s.arenas().get(name);
            if (arena == null) {
                arena = s.arenas().all().stream().filter(a -> a.rules().id.equals(name) && a.isJoinable())
                        .max(java.util.Comparator.comparingInt(a -> a.participants().size())).orElse(null);
            }
        }
        if (arena == null) {
            messages.send(sender, "admin.arena.none-free");
            return;
        }
        if (player != null && s.arenas().of(player) == null && arena.isJoinable()) {
            s.matchmaking().cancel(player.getUniqueId());
            s.games().join(player, arena);
        }
        s.actions().run(sender, "start", arena);
    }

    private static final String BOT_USAGE = "(add|fill|remove) [amount] [easy|normal] [arena]";

    private void bot(CommandSender sender, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        if (!List.of("add", "fill", "remove").contains(action)) {
            usage(sender, "bot", BOT_USAGE);
            return;
        }
        int amount = action.equals("add") ? 1 : Integer.MAX_VALUE;
        BotManager.Level level = BotManager.Level.EASY;
        String name = null;
        for (int i = 1; i < args.length; i++) {
            String value = args[i].toLowerCase(Locale.ROOT);
            if (value.matches("[1-9][0-9]{0,2}")) {
                amount = Integer.parseInt(value);
            } else if (value.equals("easy") || value.equals("normal")) {
                level = BotManager.Level.valueOf(value.toUpperCase(Locale.ROOT));
            } else {
                name = value;
            }
        }
        ArenaInstance arena = current(sender, name == null ? new String[0] : new String[] {name}, 0);
        if (arena == null) {
            return;
        }
        int count = action.equals("remove") ? s.bots().remove(arena, amount) : s.bots().add(arena, amount, level);
        if (count == 0) {
            messages.send(sender, action.equals("remove") ? "admin.bots.none" : "admin.bots.impossible", "arena", arena.id());
            return;
        }
        s.audit().write(sender, "bot " + action + " " + count + " " + arena.id());
        String key = action.equals("remove") ? "admin.bots.removed" : "admin.bots.added";
        s.bots().announce(arena, key, count);
        if (!(sender instanceof Player player) || s.arenas().of(player) != arena) {
            messages.send(sender, key, "count", count, "players", arena.participants().size(), "max", arena.rules().maximumPlayers());
        }
    }

    private void arenaCommands() {
        List<String> plain = List.of("create", "edit", "delete", "list", "setbounds", "pos1", "pos2", "setspawn", "setlobby", "setspectator", "setbridge", "setwidth", "validate");
        List<String> all = new ArrayList<>(plain);
        all.addAll(ArenaActions.NAMES);
        add("arena", "bridges.admin.arena", 1, "(" + String.join("|", all) + ") ...", this::arena, (sender, args) -> {
            if (args.length == 1) {
                return all;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            if (args.length == 2) {
                return switch (action) {
                    case "setspawn", "setbridge" -> Arrays.stream(TeamColor.values()).map(c -> c.name().toLowerCase(Locale.ROOT)).toList();
                    case "create", "list", "setbounds", "pos1", "pos2", "setlobby", "setspectator" -> List.of();
                    case "setwidth" -> List.of("3", "5", "7");
                    default -> s.arenas().all().stream().map(ArenaInstance::id).toList();
                };
            }
            return switch (action) {
                case "create" -> args.length == 3 ? List.copyOf(s.config().get().modes().keySet()) : args.length == 4 ? s.maps().library().ids() : List.of();
                case "setbridge" -> args.length == 3 ? List.of("start", "end") : List.of();
                default -> List.of();
            };
        });
    }

    private void mapCommands() {
        List<String> actions = List.of("list", "info", "generate", "generateall", "validate", "export", "preview", "paste", "cancel");
        add("map", "bridges.admin.map", 1, "(" + String.join("|", actions) + ") ...", this::map, (sender, args) -> {
            if (args.length == 1) {
                return actions;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            if (args.length == 2) {
                return List.of("list", "generateall", "cancel").contains(action) ? List.of() : s.maps().library().ids();
            }
            if (action.equals("export")) {
                return args.length == 3 ? MapAdmin.FORMATS : List.of();
            }
            if (action.equals("paste")) {
                List<String> options = new ArrayList<>(args.length == 3 ? MapAdmin.VARIANTS : List.of("0", "90", "180", "270", "dryrun", "noarena", "at=x,y,z", "world="));
                if (args.length > 3) {
                    options.remove("world=");
                    Bukkit.getWorlds().forEach(world -> options.add("world=" + world.getName()));
                }
                return options;
            }
            return List.of();
        });
    }

    // ---------------------------------------------------------------- dispatch

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                if (s.arenas().fighter(player) != null) {
                    s.menus().match(player);
                } else {
                    s.menus().main(player);
                }
            } else {
                help(sender);
            }
            return true;
        }
        String name = args[0].toLowerCase(Locale.ROOT);
        Sub sub = commands.get(name);
        if (sub == null) {
            messages.send(sender, "error.unknown-command");
            return true;
        }
        if (!sender.hasPermission(sub.permission())) {
            messages.send(sender, "error.no-permission");
            return true;
        }
        if (sub.playerOnly() && !(sender instanceof Player)) {
            messages.send(sender, "error.players-only");
            return true;
        }
        if (sender instanceof Player player && s.profiles().get(player) == null) {
            messages.send(sender, "error.profile");
            return true;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        if (rest.length < sub.arguments()) {
            usage(sender, name, sub.usage());
            return true;
        }
        sub.run().accept(sender, rest);
        return true;
    }

    private void usage(CommandSender sender, String name, String usage) {
        messages.send(sender, "error.usage", "usage", ("/bridges " + name + " " + usage).trim());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> options;
        if (args.length == 1) {
            options = commands.entrySet().stream().filter(e -> sender.hasPermission(e.getValue().permission())).map(Map.Entry::getKey).toList();
        } else {
            Sub sub = commands.get(args[0].toLowerCase(Locale.ROOT));
            options = sub == null || !sender.hasPermission(sub.permission()) ? List.of() : sub.suggest().apply(sender, Arrays.copyOfRange(args, 1, args.length));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).sorted().toList();
    }

    private void help(CommandSender sender) {
        messages.send(sender, "help.title");
        commands.forEach((name, sub) -> {
            if (sender.hasPermission(sub.permission()) && !name.equals("confirm") && !name.equals("help") && !(sub.playerOnly() && !(sender instanceof Player))) {
                messages.send(sender, "help.line", "command", name, "text", Text.of("help." + name));
            }
        });
    }

    private static UUID id(CommandSender sender) {
        return sender instanceof Player player ? player.getUniqueId() : CONSOLE;
    }

    private void confirm(CommandSender sender, Runnable action) {
        pending.put(id(sender), new Pending(action, System.currentTimeMillis() + CONFIRM_MILLIS));
        messages.send(sender, "admin.confirm", "seconds", (int) (CONFIRM_MILLIS / 1000));
    }

    private void withArena(CommandSender sender, String name, Consumer<ArenaInstance> action) {
        ArenaInstance arena = s.arenas().get(name.toLowerCase(Locale.ROOT));
        if (arena == null) {
            messages.send(sender, "error.unknown-arena", "arena", name);
        } else {
            action.accept(arena);
        }
    }

    // ---------------------------------------------------------------- players

    /** An online player's cached profile, or the stored one of somebody who is away. */
    private void withProfile(CommandSender sender, String name, Consumer<PlayerProfile> action) {
        Player online = Bukkit.getPlayerExact(name);
        PlayerProfile cached = online == null ? null : s.profiles().get(online);
        if (cached != null) {
            action.accept(cached);
            return;
        }
        s.scheduler().sync(s.repository().find(name), found -> {
            if (found.isEmpty()) {
                messages.send(sender, "error.unknown-player", "player", name);
            } else {
                action.accept(found.get());
            }
        }, error -> messages.send(sender, "error.storage"));
    }

    private void stats(CommandSender sender, String[] args) {
        if (args.length == 0 && !(sender instanceof Player)) {
            usage(sender, "stats", "(player)");
            return;
        }
        withProfile(sender, args.length == 0 ? sender.getName() : args[0], profile -> {
            if (sender instanceof Player player) {
                if (player.isOnline()) {
                    s.menus().profile(player, profile);
                }
                return;
            }
            messages.send(sender, "stats.text", "player", profile.name(), "level", s.config().get().levels().level(profile.experience()), "coins", profile.coins(),
                    "wins", profile.stat(Stat.WINS), "losses", profile.stat(Stat.LOSSES), "kills", profile.stat(Stat.KILLS), "deaths", profile.stat(Stat.DEATHS),
                    "kd", Formats.ratio(messages.language(sender), profile.stat(Stat.KILLS), profile.stat(Stat.DEATHS)));
        });
    }

    private void top(CommandSender sender, String[] args) {
        if (args.length == 0 && sender instanceof Player player) {
            s.menus().leaderboards(player);
            return;
        }
        String category = args.length == 0 ? "wins" : args[0].toLowerCase(Locale.ROOT);
        if (!LeaderboardService.CATEGORIES.contains(category)) {
            usage(sender, "top", "[" + String.join("|", LeaderboardService.CATEGORIES) + "]");
            return;
        }
        messages.send(sender, "leaderboard.title", "category", Text.of("category." + category));
        s.menus().ranking(sender, category, 10).forEach(sender::sendMessage);
        sender.sendMessage(net.kyori.adventure.text.Component.empty());
    }

    private void party(Player player, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        PartyManager parties = s.parties();
        PartyManager.Party party = parties.of(player.getUniqueId());
        switch (action) {
            case "" -> {
                if (party == null) {
                    messages.send(player, "party.help");
                } else {
                    messages.send(player, "party.list", "count", party.members().size(), "members", String.join(", ", party.members().stream()
                            .map(id -> Bukkit.getPlayer(id) == null ? "?" : Bukkit.getPlayer(id).getName()).toList()));
                }
            }
            case "invite", "accept", "kick" -> {
                Player other = args.length < 2 ? null : Bukkit.getPlayerExact(args[1]);
                if (other == null) {
                    if (args.length < 2) {
                        usage(player, "party", action + " (player)");
                    } else {
                        messages.send(player, "error.unknown-player", "player", args[1]);
                    }
                } else if (action.equals("invite")) {
                    parties.invite(player, other);
                } else if (action.equals("accept")) {
                    parties.accept(player, other);
                } else if (!parties.kick(player, other.getUniqueId(), other.getName())) {
                    messages.send(player, "party.not-leader");
                }
            }
            case "leave" -> {
                if (party == null) {
                    messages.send(player, "party.none");
                } else {
                    parties.leave(player.getUniqueId(), player.getName());
                }
            }
            case "chat" -> {
                if (args.length < 2) {
                    usage(player, "party", "chat (message)");
                } else {
                    parties.chat(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                }
            }
            default -> usage(player, "party", commands.get("party").usage());
        }
    }

    // ---------------------------------------------------------------- administration

    private void coins(CommandSender sender, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        long amount;
        try {
            amount = Long.parseLong(args[2]);
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (!List.of("give", "take", "set").contains(action) || amount < 0 || amount > MAX_COINS || amount == 0 && !action.equals("set")) {
            usage(sender, "coins", commands.get("coins").usage());
            return;
        }
        long value = amount;
        withProfile(sender, args[1], profile -> {
            s.audit().write(sender, "coins " + action + " " + profile.name() + " " + value);
            Consumer<Throwable> failed = error -> messages.send(sender, "error.storage");
            Consumer<Long> done = balance -> {
                messages.send(sender, "admin.coins", "player", profile.name(), "amount", balance);
                Player target = Bukkit.getPlayer(profile.id());
                if (target != null && !target.equals(sender) && action.equals("give")) {
                    messages.send(target, "economy.received", "amount", value);
                }
            };
            if (action.equals("set")) {
                s.scheduler().sync(s.economy().set(profile.id(), value, "admin"), done, failed);
            } else {
                s.scheduler().sync(s.economy().change(profile.id(), action.equals("give") ? value : -value, "admin", "admin:" + UUID.randomUUID()), balance -> {
                    if (balance.isEmpty()) {
                        messages.send(sender, "admin.coins-refused", "player", profile.name());
                    } else {
                        done.accept(balance.get());
                    }
                }, failed);
            }
        });
    }

    private void lobby(CommandSender sender, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        String name = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        try {
            switch (action) {
                case "setspawn", "setnpc" -> {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "error.players-only");
                    } else if (action.equals("setspawn")) {
                        s.lobby().setSpawn(player.getLocation());
                        s.audit().write(sender, "lobby setspawn");
                        messages.send(sender, "admin.lobby.spawn");
                    } else if (s.config().get().lobby().isConfigurationSection("npcs.points." + name)
                            || name.startsWith("board_") && LeaderboardService.CATEGORIES.contains(name.substring(6))) {
                        s.lobby().setPoint(name, player.getLocation());
                        s.audit().write(sender, "lobby setnpc " + name);
                        messages.send(sender, "admin.lobby.point", "point", name);
                    } else {
                        usage(sender, "lobby", "setnpc (" + String.join("|", LobbyGenerator.POINTS) + ")");
                    }
                }
                case "generate" -> {
                    if (!LobbyGenerator.ids().contains(name)) {
                        usage(sender, "lobby", "generate (" + String.join("|", LobbyGenerator.ids()) + ")");
                        return;
                    }
                    s.audit().write(sender, "lobby generate " + name);
                    messages.send(sender, "admin.map.loading", "map", name);
                    s.scheduler().sync(s.lobby().use(name, s.config().get().lobby().getLong("lobby.seed", 1)), done -> messages.send(sender, "admin.lobby.used", "lobby", name),
                            error -> messages.send(sender, "admin.failed", "reason", String.valueOf(error.getMessage())));
                }
                case "paste" -> {
                    if (!(sender instanceof Player player)) {
                        messages.send(sender, "error.players-only");
                    } else if (!LobbyGenerator.ids().contains(name)) {
                        usage(sender, "lobby", "paste (" + String.join("|", LobbyGenerator.ids()) + ")");
                    } else {
                        s.mapAdmin().plan(sender, player.getLocation(), name, true, false, 0, plan -> {
                            s.mapAdmin().describe(sender, plan);
                            if (plan.error() == null) {
                                confirm(sender, () -> s.mapAdmin().paste(sender, plan, true, false));
                            }
                        });
                    }
                }
                default -> usage(sender, "lobby", commands.get("lobby").usage());
            }
        } catch (IOException e) {
            messages.send(sender, "admin.failed", "reason", e.getMessage());
        }
    }

    private void arena(CommandSender sender, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        if (ArenaActions.NAMES.contains(action) || action.equals("delete") || action.equals("edit") || action.equals("validate")) {
            String name = args.length > 1 ? args[1] : editing.get(id(sender));
            if (name == null) {
                usage(sender, "arena", action + " (arena)");
                return;
            }
            withArena(sender, name, arena -> {
                switch (action) {
                    case "delete" -> confirm(sender, () -> s.actions().delete(sender, arena));
                    case "edit" -> {
                        editing.put(id(sender), arena.id());
                        messages.send(sender, "admin.arena.editing", "arena", arena.id());
                    }
                    case "validate" -> validate(sender, arena);
                    case "reset", "stop" -> {
                        if (arena.participants().isEmpty()) {
                            s.actions().run(sender, action, arena);
                        } else {
                            confirm(sender, () -> s.actions().run(sender, action, arena));
                        }
                    }
                    default -> s.actions().run(sender, action, arena);
                }
            });
            return;
        }
        if (action.equals("list")) {
            messages.send(sender, "admin.arena.list-title", "count", s.arenas().all().size());
            for (ArenaInstance arena : s.arenas().all()) {
                messages.send(sender, "admin.arena.list-line", "arena", arena.id(), "mode", Text.of("mode." + arena.rules().id + ".name"),
                        "state", Text.of("state." + (!arena.definition.enabled ? "disabled" : arena.stage() == null ? "loading" : arena.state().name().toLowerCase(Locale.ROOT))),
                        "players", arena.participants().size(), "max", arena.rules().maximumPlayers());
            }
            return;
        }
        if (action.equals("create")) {
            create(sender, args);
            return;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "error.players-only");
            return;
        }
        String current = editing.get(player.getUniqueId());
        if (current == null || s.arenas().get(current) == null) {
            messages.send(player, "admin.arena.none-selected");
            return;
        }
        edit(player, s.arenas().get(current), action, args);
    }

    private void validate(CommandSender sender, ArenaInstance arena) {
        try {
            if (arena.definition.strategy == ArenaDefinition.Strategy.REGION && s.editor().hasSetup(arena) && !arena.definition.enabled) {
                messages.send(sender, "admin.arena.recording", "arena", arena.id());
                s.scheduler().sync(s.editor().record(arena), problems -> report(sender, arena, problems),
                        error -> messages.send(sender, "admin.failed", "reason", String.valueOf(error.getMessage())));
                return;
            }
            for (String map : arena.definition.maps) {
                s.scheduler().sync(s.maps().get(s.maps().key(map, arena.rules())).thenApplyAsync(s.maps()::validate), problems -> report(sender, arena, problems),
                        error -> messages.send(sender, "admin.failed", "reason", String.valueOf(error.getMessage())));
            }
        } catch (ArenaEditor.SetupException e) {
            messages.send(sender, e.key, e.args);
        }
    }

    private void report(CommandSender sender, ArenaInstance arena, List<String> problems) {
        messages.send(sender, problems.stream().allMatch(p -> p.startsWith("(warning)")) ? "admin.arena.valid" : "admin.arena.invalid", "arena", arena.id());
        problems.forEach(problem -> messages.send(sender, "admin.line", "text", problem));
    }

    /** With a map the arena is ready at once; without one the player's world is prepared for a hand-built arena. */
    private void create(CommandSender sender, String[] args) {
        String name = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String mode = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : s.config().get().defaultMode().id;
        if (!SafeNames.isId(name)) {
            usage(sender, "arena", "create (name) [mode] [map]");
            return;
        }
        if (s.arenas().get(name) != null) {
            messages.send(sender, "admin.arena.exists", "arena", name);
            return;
        }
        Ruleset rules = s.config().get().modes().get(mode);
        if (rules == null) {
            messages.send(sender, "error.unknown-mode", "mode", mode);
            return;
        }
        String map = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : null;
        if (map != null && !s.maps().isKnown(map)) {
            messages.send(sender, "error.unknown-map", "map", map);
            return;
        }
        if (map == null && !(sender instanceof Player)) {
            usage(sender, "arena", "create (name) (mode) (map)");
            return;
        }
        try {
            s.audit().write(sender, "arena create " + name + " " + mode + (map == null ? "" : " " + map));
            if (map != null) {
                s.arenas().create(name, mode, List.of(map), ArenaDefinition.Strategy.INSTANCE, "");
                messages.send(sender, "admin.arena.created", "arena", name);
            } else {
                s.arenas().create(name, mode, List.of(), ArenaDefinition.Strategy.REGION, ((Player) sender).getWorld().getName());
                editing.put(id(sender), name);
                messages.send(sender, "admin.arena.setup", "arena", name, "teams", String.join(", ", rules.colors.stream().limit(rules.teams)
                        .map(c -> c.name().toLowerCase(Locale.ROOT)).toList()));
            }
        } catch (IOException e) {
            messages.send(sender, "admin.failed", "reason", e.getMessage());
        }
    }

    private void edit(Player player, ArenaInstance arena, String action, String[] args) {
        if (arena.definition.enabled) {
            messages.send(player, "admin.arena.disable-first", "arena", arena.id());
            return;
        }
        Location at = player.getLocation();
        try {
            switch (action) {
                case "pos1", "pos2" -> s.editor().set(arena, action, at);
                case "setbounds" -> {
                    Location[] corners = s.integrations().isConnected("WorldEdit") ? WorldEditHook.selection(player) : null;
                    if (corners == null) {
                        messages.send(player, "admin.setup.no-selection");
                        return;
                    }
                    s.editor().set(arena, "pos1", corners[0]);
                    s.editor().set(arena, "pos2", corners[1]);
                }
                case "setlobby" -> s.editor().set(arena, "lobby", at);
                case "setspectator" -> s.editor().set(arena, "spectator", at);
                case "setspawn", "setbridge" -> {
                    int team = args.length < 2 ? -1 : teamIndex(arena, args[1]);
                    boolean bridge = action.equals("setbridge");
                    if (team < 0 || bridge && (args.length < 3 || !List.of("start", "end").contains(args[2].toLowerCase(Locale.ROOT)))) {
                        usage(player, "arena", bridge ? "setbridge (team) (start|end)" : "setspawn (team) [radius]");
                        return;
                    }
                    s.editor().set(arena, "teams." + team + "." + (bridge ? "bridge-" + args[2].toLowerCase(Locale.ROOT) : "spawn"), at);
                    if (!bridge && args.length > 2) {
                        s.editor().set(arena, "teams." + team + ".radius", number(args[2], 5, 200));
                    }
                }
                case "setwidth" -> s.editor().set(arena, "bridge-width", number(args.length < 2 ? "" : args[1], 3, 11));
                default -> {
                    usage(player, "arena", commands.get("arena").usage());
                    return;
                }
            }
            List<String> missing = s.editor().missing(arena);
            messages.send(player, missing.isEmpty() ? "admin.setup.complete" : "admin.setup.saved", "arena", arena.id(), "missing", String.join(", ", missing));
        } catch (ArenaEditor.SetupException e) {
            messages.send(player, e.key, e.args);
        } catch (IOException | IllegalArgumentException e) {
            messages.send(player, "admin.failed", "reason", e.getMessage());
        }
    }

    private static int number(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text);
            if (value >= min && value <= max) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Reported below.
        }
        throw new IllegalArgumentException(min + " - " + max);
    }

    private static int teamIndex(ArenaInstance arena, String name) {
        for (int i = 0; i < arena.rules().teams; i++) {
            if (arena.rules().colors.get(i).name().equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    private void map(CommandSender sender, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        MapAdmin admin = s.mapAdmin();
        switch (action) {
            case "list" -> {
                admin.list(sender);
                return;
            }
            case "cancel" -> {
                messages.send(sender, admin.cancel() ? "admin.map.cancelled" : "admin.map.nothing-running");
                return;
            }
            case "generateall" -> {
                s.audit().write(sender, "map generateall");
                messages.send(sender, admin.generateAll(sender) ? "admin.map.all-started" : "admin.map.busy");
                return;
            }
            default -> { }
        }
        String map = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        if (!s.maps().library().ids().contains(map)) {
            messages.send(sender, "error.unknown-map", "map", map);
            return;
        }
        switch (action) {
            case "info" -> admin.info(sender, map);
            case "validate" -> admin.validate(sender, map);
            case "preview" -> admin.preview(sender, map);
            case "generate" -> {
                Long seed = null;
                if (args.length > 2) {
                    try {
                        seed = Long.parseLong(args[2]);
                    } catch (NumberFormatException e) {
                        usage(sender, "map", "generate (map) [seed]");
                        return;
                    }
                }
                s.audit().write(sender, "map generate " + map + (seed == null ? "" : " " + seed));
                admin.generate(sender, map, seed);
            }
            case "export" -> {
                String format = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "all";
                if (MapAdmin.FORMATS.contains(format)) {
                    admin.export(sender, map, format);
                } else {
                    usage(sender, "map", "export (map) (" + String.join("|", MapAdmin.FORMATS) + ")");
                }
            }
            case "paste" -> paste(sender, map, args);
            default -> usage(sender, "map", commands.get("map").usage());
        }
    }

    /** /bridges map paste (map) [variant] [rotation] [at=x,y,z] [world=name] [dryrun] [noarena] */
    private void paste(CommandSender sender, String map, String[] args) {
        Location at = sender instanceof Player player ? player.getLocation() : null;
        var world = at == null ? null : at.getWorld();
        double[] position = at == null ? null : new double[] {at.getX(), at.getY(), at.getZ()};
        String variant = "no_bridges";
        int turns = 0;
        boolean dry = false;
        boolean register = true;
        for (String raw : Arrays.copyOfRange(args, 2, args.length)) {
            String option = raw.toLowerCase(Locale.ROOT);
            try {
                if (MapAdmin.VARIANTS.contains(option)) {
                    variant = option;
                } else if (List.of("0", "90", "180", "270").contains(option)) {
                    turns = Integer.parseInt(option) / 90;
                } else if (option.equals("dryrun")) {
                    dry = true;
                } else if (option.equals("noarena")) {
                    register = false;
                } else if (option.startsWith("world=") && Bukkit.getWorld(raw.substring(6)) != null) {
                    world = Bukkit.getWorld(raw.substring(6));
                } else if (option.startsWith("at=")) {
                    position = Arrays.stream(option.substring(3).split(",")).mapToDouble(Double::parseDouble).toArray();
                    if (position.length != 3 || Math.abs(position[0]) > 29_000_000 || Math.abs(position[2]) > 29_000_000) {
                        throw new NumberFormatException();
                    }
                } else {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                usage(sender, "map", "paste (map) [no_bridges|with_bridges] [0|90|180|270] [at=x,y,z] [world=name] [dryrun] [noarena]");
                return;
            }
        }
        if (world == null || position == null) {
            usage(sender, "map", "paste (map) at=x,y,z world=name");
            return;
        }
        boolean open = variant.equals("with_bridges");
        boolean dryRun = dry;
        boolean registered = register && !open;
        s.mapAdmin().plan(sender, new Location(world, position[0], position[1], position[2]), map, false, open, turns, plan -> {
            s.mapAdmin().describe(sender, plan);
            if (dryRun) {
                messages.send(sender, "admin.map.dry-run");
            } else if (plan.error() == null) {
                confirm(sender, () -> s.mapAdmin().paste(sender, plan, false, registered));
            }
        });
    }

    public void forget(UUID player) {
        pending.remove(player);
        editing.remove(player);
    }
}
