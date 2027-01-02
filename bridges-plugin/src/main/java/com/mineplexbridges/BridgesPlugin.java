package com.mineplexbridges;

import com.mineplexbridges.abilities.Abilities;
import com.mineplexbridges.abilities.AbilityManager;
import com.mineplexbridges.abilities.GadgetManager;
import com.mineplexbridges.admin.ArenaEditor;
import com.mineplexbridges.admin.AuditLog;
import com.mineplexbridges.admin.MapAdmin;
import com.mineplexbridges.api.BridgesApi;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.ArenaResetService;
import com.mineplexbridges.bots.BotManager;
import com.mineplexbridges.bridges.BridgeManager;
import com.mineplexbridges.combat.CombatManager;
import com.mineplexbridges.command.ArenaActions;
import com.mineplexbridges.command.BridgesCommand;
import com.mineplexbridges.command.DebugCommand;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.economy.RewardManager;
import com.mineplexbridges.game.DeathmatchManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.game.GameListener;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.generator.maps.MapLibrary;
import com.mineplexbridges.gui.AdminMenus;
import com.mineplexbridges.gui.GUIManager;
import com.mineplexbridges.gui.PlayerMenus;
import com.mineplexbridges.hazards.HazardManager;
import com.mineplexbridges.integration.CitizensHook;
import com.mineplexbridges.integration.IntegrationManager;
import com.mineplexbridges.integration.LuckPermsHook;
import com.mineplexbridges.integration.MiniPlaceholdersHook;
import com.mineplexbridges.integration.PlaceholderApiHook;
import com.mineplexbridges.integration.PlaceholderSource;
import com.mineplexbridges.integration.ProxyConnector;
import com.mineplexbridges.integration.VaultHook;
import com.mineplexbridges.integration.WorldEditHook;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.listeners.SessionListener;
import com.mineplexbridges.lobby.HotbarService;
import com.mineplexbridges.lobby.LobbyListener;
import com.mineplexbridges.lobby.LobbyManager;
import com.mineplexbridges.lobby.NpcManager;
import com.mineplexbridges.lobby.VanillaNpcProvider;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.loot.LootManager;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.maps.StructurePaster;
import com.mineplexbridges.matchmaking.MatchmakingManager;
import com.mineplexbridges.matchmaking.PartyManager;
import com.mineplexbridges.mining.MiningManager;
import com.mineplexbridges.platform.AttributeResolver;
import com.mineplexbridges.platform.BlockPalette;
import com.mineplexbridges.platform.ItemComponentAdapter;
import com.mineplexbridges.platform.MaterialResolver;
import com.mineplexbridges.platform.ParticleResolver;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.platform.SoundResolver;
import com.mineplexbridges.platform.VersionAdapter;
import com.mineplexbridges.platform.WorldAdapter;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.progression.ProgressManager;
import com.mineplexbridges.scoreboard.ScoreboardManager;
import com.mineplexbridges.spectator.SpectatorManager;
import com.mineplexbridges.statistics.LeaderboardService;
import com.mineplexbridges.storage.DatabaseManager;
import com.mineplexbridges.storage.PlayerRepository;
import com.mineplexbridges.team.TeamManager;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;

/** Builds all services in order and connects them. Contains no game logic. */
public final class BridgesPlugin extends JavaPlugin {

    private static final String NAMESPACE = "bridges";

    private ConfigManager config;
    private MessageService messages;
    private SchedulerAdapter scheduler;
    private DatabaseManager database;
    private PlayerProfileManager profiles;
    private ArenaManager arenas;
    private GameManager games;
    private ArenaResetService resets;
    private StructurePaster paster;
    private NpcManager npcs;
    private LobbyManager lobby;
    private ScoreboardManager scoreboards;
    private GUIManager gui;
    private GadgetManager gadgets;
    private ProgressManager progress;
    private AbilityManager abilities;
    private HotbarService hotbar;
    private ParticleResolver particles;
    private PlayerMenus menus;
    private MatchmakingManager matchmaking;
    private ProxyConnector proxy;
    private BotManager bots;

    @Override
    public void onEnable() {
        long started = System.currentTimeMillis();
        VersionAdapter version = VersionAdapter.parse(Bukkit.getMinecraftVersion());
        if (!version.isSupported()) {
            getLogger().severe("Minecraft " + Bukkit.getMinecraftVersion() + " is not supported. Use Paper 1.21.11 or newer.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            start();
            getLogger().info("Enabled in " + (System.currentTimeMillis() - started) + " ms; arenas are being prepared in the background");
        } catch (SQLException e) {
            // The message of the driver may name the host, never the password.
            getLogger().severe("No database connection, the plugin stays disabled. Check storage.yml. " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        } catch (IOException | RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE, "Startup failed, the plugin stays disabled", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void start() throws IOException, SQLException {
        // platform and configuration
        config = new ConfigManager(getDataFolder().toPath(), getLogger(), new MapLibrary().ids());
        config.installDefaults();
        config.load();
        scheduler = new SchedulerAdapter(this, config.get().performance("worker-threads", 2, 1, 16));
        MaterialResolver materials = new MaterialResolver(getLogger());
        BlockPalette palette = new BlockPalette(materials);
        particles = new ParticleResolver(getLogger());
        AttributeResolver attributes = new AttributeResolver(NAMESPACE);
        ItemComponentAdapter items = new ItemComponentAdapter(NAMESPACE);
        WorldAdapter worlds = new WorldAdapter(getLogger());
        AuditLog audit = new AuditLog(getDataFolder().toPath(), scheduler, getLogger());

        // players and storage
        database = new DatabaseManager(config.storage(System.getenv()), getLogger());
        database.open();
        PlayerRepository repository = new PlayerRepository(database, Math.max(0, config.get().economy().getLong("economy.starting-balance", 0)));
        profiles = new PlayerProfileManager(repository, scheduler, config, getLogger());
        messages = new MessageService(config, getLogger(), profiles::language);
        messages.load();
        profiles.failureMessage(() -> messages.shared("error.profile"));
        Effects effects = new Effects(config, new SoundResolver(getLogger()), particles, profiles);
        EconomyManager economy = new EconomyManager(config, repository, profiles, scheduler);
        PartyManager parties = new PartyManager(config, messages);
        progress = new ProgressManager(config, repository, economy, messages, effects, scheduler);
        RewardManager rewards = new RewardManager(config, repository, profiles, progress, messages, scheduler);
        LeaderboardService leaderboards = new LeaderboardService(repository, scheduler);
        CosmeticManager cosmetics = new CosmeticManager(config, profiles, effects);

        // worlds
        MapService maps = new MapService(config, scheduler, palette, getLogger());
        paster = new StructurePaster(this, config, scheduler);
        hotbar = new HotbarService(config, messages, items, materials);
        lobby = new LobbyManager(config, maps, worlds, scheduler, hotbar, messages, attributes, cosmetics, getLogger());
        int recovered = worlds.recover();
        if (recovered > 0) {
            getLogger().info("Removed " + recovered + " arena worlds left behind by the last run");
        }
        resets = new ArenaResetService(this, config, maps, worlds, paster, scheduler, getLogger(), lobby::evacuate);
        arenas = new ArenaManager(config, maps, resets, scheduler, getLogger());
        npcs = new NpcManager(this, config, messages, arenas, leaderboards, materials, new VanillaNpcProvider(config));

        // match
        TeamManager teams = new TeamManager(config, parties::among);
        KitManager kits = new KitManager(config, profiles, items, materials, messages);
        CombatManager combat = new CombatManager(arenas);
        gadgets = new GadgetManager(this, combat, effects);
        Abilities types = new Abilities(combat, effects, gadgets, attributes, materials, messages, scheduler);
        abilities = new AbilityManager(config, arenas, kits, types, gadgets, effects, messages, items, materials);
        BridgeManager bridges = new BridgeManager(config, palette, effects, scheduler);
        LootManager loot = new LootManager(config, materials);
        MiningManager mining = new MiningManager();
        DeathmatchManager deathmatch = new DeathmatchManager(messages, effects);
        SpectatorManager spectators = new SpectatorManager(this, arenas, messages, attributes, hotbar);
        games = new GameManager(new GameManager.Services(config, arenas, resets, maps, teams, kits, abilities, gadgets, bridges, loot, mining, deathmatch, spectators, lobby,
                hotbar, rewards, cosmetics, messages, effects, attributes, scheduler, getLogger()));
        bots = new BotManager(this, arenas, games, messages);
        games.connect(bots);
        spectators.connect(bots::body);
        HazardManager hazards = new HazardManager(arenas, bridges, messages, effects, cosmetics);

        // interface
        matchmaking = new MatchmakingManager(config, arenas, games, parties, profiles, messages);
        scoreboards = new ScoreboardManager(config, messages, arenas, profiles, bridges, deathmatch);
        gui = new GUIManager(config, messages, items, materials, effects);
        menus = new PlayerMenus(new PlayerMenus.Services(config, messages, gui, arenas, games, matchmaking, kits, cosmetics, economy, profiles, progress, leaderboards, rewards,
                teams, spectators, maps, effects, this::refreshPlayer));
        proxy = new ProxyConnector(this, config);
        hotbar.actions(this::action);
        lobby.connect(npcs::points, player -> arenas.of(player) != null, player -> { });
        ArenaEditor editor = new ArenaEditor(config, arenas, maps, scheduler, getLogger());
        ArenaActions actions = new ArenaActions(arenas, games, editor, maps, messages, scheduler, audit);
        MapAdmin mapAdmin = new MapAdmin(config, maps, paster, arenas, lobby, messages, scheduler, audit);
        AdminMenus adminMenus = new AdminMenus(gui, messages, arenas, actions, maps, mapAdmin, bots, audit);
        IntegrationManager integrations = new IntegrationManager(config, getLogger());
        String version = getPluginMeta().getVersion();
        DebugCommand debug = new DebugCommand(new DebugCommand.Services(config, messages, arenas, games, maps, resets, paster, kits, loot, matchmaking, database, scheduler,
                integrations, audit, version));
        BridgesCommand command = new BridgesCommand(new BridgesCommand.Services(config, messages, arenas, games, matchmaking, parties, profiles, repository, economy, menus,
                adminMenus, actions, editor, maps, mapAdmin, lobby, scheduler, integrations, audit, debug, bots, this::reload, this::hub));
        PluginCommand registered = getCommand("bridges");
        registered.setExecutor(command);
        registered.setTabCompleter(command);

        SessionListener sessions = new SessionListener(config, messages, arenas, games, lobby, npcs, profiles, parties, matchmaking, scoreboards, rewards, cosmetics, getLogger());
        listen(profiles, sessions, gui, bots, new LobbyListener(lobby, hotbar, npcs),
                new GameListener(arenas, games, combat, mining, bridges, abilities, kits, spectators, hotbar, hazards, messages), new Listener() {
                    @EventHandler
                    public void onQuit(PlayerQuitEvent event) {
                        command.forget(event.getPlayer().getUniqueId());
                    }
                });
        getServer().getServicesManager().register(BridgesApi.class, new BridgesApiService(config, arenas, games, profiles, economy), this, ServicePriority.Normal);

        // clocks
        applySettings();
        profiles.start();
        progress.syncDefinitions();
        leaderboards.start(npcs::refresh);
        lobby.open();
        arenas.load();
        scheduler.timer(20, () -> {
            games.tick();
            matchmaking.tick();
        });
        scheduler.timer(5, gadgets::tick);
        scheduler.timer(4, bots::tick);
        scheduler.timer(config.get().performance("hazard-ticks", 5, 1, 40), hazards::tick);
        scheduler.timer(config.get().performance("scoreboard-ticks", 10, 2, 100), scoreboards::tick);
        scheduler.timer(config.get().performance("lobby-trail-ticks", 5, 1, 100), lobby::tick);
        scheduler.timer(100, npcs::refresh);

        // Other plugins may still be starting; connect when the server is ready.
        PlaceholderSource source = new PlaceholderSource(profiles, arenas, config, messages);
        scheduler.later(1, () -> {
            integrations.connect("PlaceholderAPI", () -> PlaceholderApiHook.connect(source, messages, version));
            integrations.connect("MiniPlaceholders", () -> MiniPlaceholdersHook.connect(source));
            integrations.connect("LuckPerms", () -> LuckPermsHook.connect(sessions));
            integrations.connect("WorldEdit", () -> WorldEditHook.connect());
            integrations.connect("Citizens", () -> npcs.provider(new CitizensHook()));
            if (config.get().economy().getBoolean("economy.provide-vault", false)) {
                integrations.connect("Vault", () -> VaultHook.connect(this, economy, profiles,
                        () -> PlainTextComponentSerializer.plainText().serialize(messages.shared("currency"))));
            }
        });
    }

    private void listen(Listener... listeners) {
        for (Listener listener : listeners) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
    }

    private void applySettings() {
        particles.limit(config.get().performance("particles-per-effect", 40, 1, 500));
        abilities.validate(getLogger());
    }

    /** Hotbar items and lobby figures all end up here. */
    private void action(Player player, String action) {
        if (profiles.get(player) == null) {
            return;
        }
        String[] parts = action.split(" ", 2);
        switch (parts[0]) {
            case "play" -> matchmaking.play(player, parts.length > 1 ? parts[1].trim() : null);
            case "menu" -> menus.main(player);
            case "modes" -> menus.modes(player);
            case "arenas" -> menus.arenas(player, 0);
            case "spectate" -> menus.spectate(player, 0);
            case "kits" -> menus.kits(player, 0);
            case "profile" -> menus.profile(player, profiles.get(player));
            case "shop" -> menus.shop(player);
            case "cosmetics" -> menus.cosmetics(player);
            case "settings" -> menus.settings(player);
            case "leaderboards" -> menus.leaderboards(player);
            case "quests" -> menus.quests(player, "DAILY");
            case "tutorial" -> messages.send(player, "tutorial");
            case "teams" -> menus.teams(player);
            case "vote" -> menus.vote(player);
            case "leave" -> games.leave(player);
            case "teleporter" -> menus.teleporter(player, 0);
            case "match" -> menus.match(player);
            case "hub" -> hub(player);
            default -> getLogger().warning("lobby.yml: unknown action '" + action + "'");
        }
    }

    private void hub(Player player) {
        if (arenas.of(player) != null) {
            messages.send(player, "error.not-now");
        } else if (!proxy.hub(player)) {
            messages.send(player, "error.no-hub");
        }
    }

    /** After a language change everything a player sees is written again. */
    private void refreshPlayer(Player player) {
        npcs.show(player);
        if (lobby.isInside(player)) {
            hotbar.lobby(player);
        } else if (arenas.of(player) != null && arenas.of(player).state().isJoinable()) {
            hotbar.waiting(player, games.canVote(arenas.of(player)));
        }
    }

    private void reload(CommandSender sender) {
        try {
            List<String> problems = config.load().problems();
            messages.load();
            applySettings();
            progress.syncDefinitions();
            gui.closeAll();
            arenas.refresh();
            npcs.refresh();
            Bukkit.getOnlinePlayers().stream().filter(lobby::isInside).forEach(hotbar::lobby);
            messages.send(sender, problems.isEmpty() ? "admin.reloaded" : "admin.reloaded-problems", "count", problems.size());
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.WARNING, "Reload failed, the previous settings stay active", e);
            messages.send(sender, "admin.failed", "reason", String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void onDisable() {
        // Matches that are still running end without a result; nobody loses or wins anything.
        run("menus", () -> gui.closeAll(), gui);
        run("scoreboards", () -> scoreboards.shutdown(), scoreboards);
        run("figures", () -> npcs.clear(), npcs);
        run("pasting", () -> paster.shutdown(), paster);
        run("bots", () -> bots.shutdown(), bots);
        run("gadgets", () -> arenas.all().forEach(gadgets::clear), gadgets);
        run("players", () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (arenas.of(player) != null) {
                    com.mineplexbridges.player.SavedState.reset(player, org.bukkit.GameMode.ADVENTURE, new AttributeResolver(NAMESPACE));
                    lobby.evacuate(player);
                }
            }
        }, lobby);
        run("arenas", () -> resets.shutdown(), resets);
        run("profiles", () -> profiles.saveAll(), profiles);
        run("database", () -> {
            if (!database.close(10_000)) {
                getLogger().severe("Some database work could not be finished within 10 seconds");
            }
        }, database);
        run("workers", () -> scheduler.shutdown(), scheduler);
    }

    /** One failing step must not keep the later ones from running, above all saving. */
    private void run(String name, Runnable step, Object service) {
        if (service == null) {
            return;
        }
        try {
            step.run();
        } catch (RuntimeException e) {
            getLogger().log(Level.WARNING, "Problem while stopping: " + name, e);
        }
    }
}
