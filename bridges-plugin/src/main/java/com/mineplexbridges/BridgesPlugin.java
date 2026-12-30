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
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Creates every service, connects them to each other, and takes them down again in the opposite order. */
public final class BridgesPlugin extends JavaPlugin {

    private static final String NAMESPACE = "mineplexbridges";

    private ConfigManager config;
    private SchedulerAdapter scheduler;
    private DatabaseManager database;
    private MessageService messages;
    private PlayerProfileManager profiles;
    private ProgressManager progress;
    private AbilityManager abilities;
    private StructurePaster paster;
    private ArenaResetService resets;
    private ArenaManager arenas;
    private LobbyManager lobby;
    private HotbarService hotbar;
    private NpcManager npcs;
    private ScoreboardManager scoreboards;
    private GUIManager gui;
    private GameManager games;
    private MatchmakingManager matchmaking;
    private ProxyConnector proxy;
    private PlayerMenus menus;

    @Override
    public void onEnable() {
        try {
            start();
        } catch (IOException | SQLException | RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE, "MineplexBridges could not start: " + e.getMessage(), e);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    private void start() throws IOException, SQLException {
        Logger logger = getLogger();
        String version = getPluginMeta().getVersion();
        VersionAdapter server = VersionAdapter.parse(Bukkit.getMinecraftVersion());
        if (!server.isSupported()) {
            throw new IllegalStateException("Minecraft " + server.raw() + " is too old, 1.21.11 or newer is needed");
        }

        // ---- configuration, storage and platform
        config = new ConfigManager(getDataFolder().toPath(), logger, new MapLibrary().ids());
        config.installDefaults();
        config.load();
        scheduler = new SchedulerAdapter(this, config.get().performance("worker-threads", 2, 1, 16));
        database = new DatabaseManager(config.storage(System.getenv()), logger);
        database.open();
        PlayerRepository repository = new PlayerRepository(database, Math.max(0, config.get().economy().getLong("economy.starting-balance", 0)));
        MaterialResolver materials = new MaterialResolver(logger);
        AttributeResolver attributes = new AttributeResolver(NAMESPACE);
        ItemComponentAdapter items = new ItemComponentAdapter(NAMESPACE);
        BlockPalette palette = new BlockPalette(materials);
        WorldAdapter worlds = new WorldAdapter(logger);
        int recovered = worlds.recover();
        if (recovered > 0) {
            logger.info("Removed " + recovered + " arena worlds left over from an unclean stop");
        }

        // ---- players, texts and looks
        profiles = new PlayerProfileManager(repository, scheduler, config, logger);
        messages = new MessageService(config, logger, profiles::language);
        messages.load();
        profiles.failureMessage(() -> messages.shared("error.profile"));
        Effects effects = new Effects(config, new SoundResolver(logger), new ParticleResolver(logger), profiles);
        CosmeticManager cosmetics = new CosmeticManager(config, profiles, effects);
        EconomyManager economy = new EconomyManager(config, repository, profiles, scheduler);
        progress = new ProgressManager(config, repository, economy, messages, effects, scheduler);
        RewardManager rewards = new RewardManager(config, repository, profiles, progress, messages, scheduler);

        // ---- worlds
        MapService maps = new MapService(config, scheduler, palette, logger);
        hotbar = new HotbarService(config, messages, items, materials);
        lobby = new LobbyManager(config, maps, worlds, scheduler, hotbar, messages, attributes, cosmetics, logger);
        paster = new StructurePaster(this, config, scheduler);
        resets = new ArenaResetService(this, config, maps, worlds, paster, scheduler, logger, lobby::evacuate);
        arenas = new ArenaManager(config, maps, resets, scheduler, logger);

        // ---- the match
        CombatManager combat = new CombatManager(arenas);
        KitManager kits = new KitManager(config, profiles, items, materials, messages);
        GadgetManager gadgets = new GadgetManager(this, combat, effects);
        abilities = new AbilityManager(config, arenas, kits, new Abilities(combat, effects, gadgets, attributes, materials, messages, scheduler), gadgets, effects, messages,
                items, materials);
        abilities.validate(logger);
        BridgeManager bridges = new BridgeManager(config, palette, effects, scheduler);
        LootManager loot = new LootManager(config, materials);
        MiningManager mining = new MiningManager();
        DeathmatchManager deathmatch = new DeathmatchManager(messages, effects);
        SpectatorManager spectators = new SpectatorManager(this, arenas, messages, attributes, hotbar);
        PartyManager parties = new PartyManager(config, messages);
        TeamManager teams = new TeamManager(config, parties::among);
        games = new GameManager(new GameManager.Services(config, arenas, resets, maps, teams, kits, abilities, gadgets, bridges, loot, mining, deathmatch, spectators, lobby,
                hotbar, rewards, cosmetics, messages, effects, attributes, scheduler, logger));
        matchmaking = new MatchmakingManager(config, arenas, games, parties, profiles, messages);
        HazardManager hazards = new HazardManager(arenas, bridges, messages, effects, cosmetics);

        // ---- lobby and menus
        LeaderboardService leaderboards = new LeaderboardService(repository, scheduler);
        npcs = new NpcManager(this, config, messages, arenas, leaderboards, materials, new VanillaNpcProvider(config));
        scoreboards = new ScoreboardManager(config, messages, arenas, profiles, bridges, deathmatch);
        gui = new GUIManager(config, messages, items, materials, effects);
        menus = new PlayerMenus(new PlayerMenus.Services(config, messages, gui, arenas, games, matchmaking, kits, cosmetics, economy, profiles, progress, leaderboards, rewards,
                teams, spectators, maps, effects, this::languageChanged));
        proxy = new ProxyConnector(this, config);
        hotbar.actions(this::act);

        // ---- administration
        IntegrationManager integrations = new IntegrationManager(config, logger);
        AuditLog audit = new AuditLog(getDataFolder().toPath(), scheduler, logger);
        ArenaEditor editor = new ArenaEditor(config, arenas, maps, scheduler, logger);
        ArenaActions actions = new ArenaActions(arenas, games, editor, maps, messages, scheduler, audit);
        MapAdmin mapAdmin = new MapAdmin(config, maps, paster, arenas, lobby, messages, scheduler, audit);
        AdminMenus adminMenus = new AdminMenus(gui, messages, arenas, actions, maps, mapAdmin, audit);
        DebugCommand debug = new DebugCommand(new DebugCommand.Services(config, messages, arenas, games, maps, resets, paster, kits, loot, matchmaking, database, scheduler,
                integrations, audit, version));
        BridgesCommand command = new BridgesCommand(new BridgesCommand.Services(config, messages, arenas, games, matchmaking, parties, profiles, repository, economy, menus,
                adminMenus, actions, editor, maps, mapAdmin, lobby, scheduler, integrations, audit, debug, this::reload, this::hub));
        PluginCommand registered = getCommand("bridges");
        if (registered == null) {
            throw new IllegalStateException("The command /bridges is missing in plugin.yml");
        }
        registered.setExecutor(command);
        registered.setTabCompleter(command);

        // ---- events
        SessionListener sessions = new SessionListener(config, messages, arenas, games, lobby, npcs, profiles, parties, matchmaking, scoreboards, rewards, cosmetics, logger);
        for (Listener listener : List.of(sessions, profiles, gui, new LobbyListener(lobby, hotbar, npcs),
                new GameListener(arenas, games, combat, mining, bridges, abilities, kits, spectators, hotbar, hazards, messages))) {
            Bukkit.getPluginManager().registerEvents(listener, this);
        }

        // ---- running
        profiles.start();
        progress.syncDefinitions();
        lobby.connect(npcs::points, player -> arenas.of(player) != null, npcs::show);
        lobby.open();
        arenas.load();
        leaderboards.start(npcs::refresh);
        scheduler.timer(20, games::tick);
        scheduler.timer(20, matchmaking::tick);
        scheduler.timer(100, npcs::refresh);
        scheduler.timer(5, gadgets::tick);
        scheduler.timer(config.get().performance("hazard-ticks", 5, 1, 20), hazards::tick);
        scheduler.timer(config.get().performance("scoreboard-ticks", 10, 2, 100), scoreboards::tick);
        scheduler.timer(config.get().performance("lobby-trail-ticks", 5, 1, 100), lobby::tick);
        Bukkit.getServicesManager().register(BridgesApi.class, new BridgesApiService(config, arenas, games, profiles, economy), this, ServicePriority.Normal);
        integrate(integrations, sessions, economy, version);
        logger.info("MineplexBridges " + version + " is running on Minecraft " + server.raw() + " with " + arenas.all().size() + " arenas");
    }

    /** Every hook is a lambda, not a method reference: a reference would load the class even when the other plugin is missing. */
    private void integrate(IntegrationManager integrations, SessionListener sessions, EconomyManager economy, String version) {
        PlaceholderSource source = new PlaceholderSource(profiles, arenas, config, messages);
        integrations.connect("PlaceholderAPI", () -> PlaceholderApiHook.connect(source, messages, version));
        integrations.connect("MiniPlaceholders", () -> MiniPlaceholdersHook.connect(source));
        if (config.get().economy().getBoolean("economy.provide-vault", false)) {
            integrations.connect("Vault", () -> VaultHook.connect(this, economy, profiles, () -> PlainTextComponentSerializer.plainText().serialize(messages.shared("currency"))));
        }
        integrations.connect("LuckPerms", () -> LuckPermsHook.connect(sessions));
        integrations.connect("Citizens", () -> npcs.provider(new CitizensHook()));
        integrations.connect("WorldEdit", () -> WorldEditHook.connect());
        // FastAsyncWorldEdit answers to both names; its own is only used when the first one is not known.
        if (!integrations.isConnected("WorldEdit")) {
            integrations.connect("FastAsyncWorldEdit", "worldedit", () -> WorldEditHook.connect());
        }
    }

    // ---------------------------------------------------------------- actions of items and figures

    private void act(Player player, String raw) {
        if (profiles.get(player) == null) {
            messages.send(player, "error.profile");
            return;
        }
        String[] parts = raw.trim().toLowerCase(Locale.ROOT).split("\\s+", 2);
        switch (parts[0]) {
            case "play" -> matchmaking.play(player, parts.length > 1 ? parts[1] : null);
            case "menu" -> menus.main(player);
            case "modes" -> menus.modes(player);
            case "arenas" -> menus.arenas(player, 0);
            case "kits" -> menus.kits(player, 0);
            case "shop" -> menus.shop(player);
            case "cosmetics" -> menus.cosmetics(player);
            case "profile" -> menus.profile(player, profiles.get(player));
            case "leaderboards" -> menus.leaderboards(player);
            case "quests" -> menus.quests(player, "DAILY");
            case "achievements" -> menus.achievements(player, 0);
            case "settings" -> menus.settings(player);
            case "teams" -> menus.teams(player);
            case "vote" -> menus.vote(player);
            case "teleporter" -> menus.teleporter(player, 0);
            case "match" -> menus.match(player);
            case "tutorial" -> messages.send(player, "tutorial");
            case "leave" -> games.leave(player);
            case "hub" -> hub(player);
            default -> getLogger().warning("Unknown action '" + raw + "' in lobby.yml");
        }
    }

    /** To the proxy's hub server if there is one, otherwise to the lobby of this server. */
    private void hub(Player player) {
        matchmaking.cancel(player.getUniqueId());
        if (!proxy.hub(player) && !games.leave(player)) {
            lobby.send(player);
        }
    }

    private void languageChanged(Player player) {
        npcs.show(player);
        if (lobby.isInside(player)) {
            hotbar.lobby(player);
        } else if (arenas.of(player) != null && arenas.of(player).state().isJoinable()) {
            hotbar.waiting(player, games.canVote(arenas.of(player)));
        }
    }

    private void reload(CommandSender sender) {
        try {
            config.installDefaults();
            config.load();
            messages.load();
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.WARNING, "Reload failed, the previous configuration stays active", e);
            messages.send(sender, "admin.reload-failed", "reason", String.valueOf(e.getMessage()));
            return;
        }
        abilities.validate(getLogger());
        progress.syncDefinitions();
        arenas.refresh();
        npcs.respawn();
        Bukkit.getOnlinePlayers().stream().filter(lobby::isInside).forEach(hotbar::lobby);
        List<String> problems = config.get().problems();
        messages.send(sender, problems.isEmpty() ? "admin.reloaded" : "admin.reloaded-problems", "count", problems.size());
        problems.stream().limit(10).forEach(problem -> messages.send(sender, "admin.line", "text", problem));
    }

    // ---------------------------------------------------------------- stopping

    private void quietly(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "A part of the plugin did not stop cleanly", e);
        }
    }

    /** Also runs after a failed start, so everything may still be missing. */
    @Override
    public void onDisable() {
        if (gui != null) {
            quietly(gui::closeAll);
        }
        if (arenas != null) {
            // Items of a match must not leave it.
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                if (arenas.of(player) != null) {
                    quietly(() -> lobby.send(player));
                }
            }
            quietly(paster::shutdown);
            quietly(() -> resets.shutdown(arenas.stages()));
        }
        if (scoreboards != null) {
            quietly(scoreboards::shutdown);
        }
        if (npcs != null) {
            quietly(npcs::clear);
        }
        if (profiles != null) {
            quietly(profiles::saveAll);
        }
        if (scheduler != null) {
            quietly(scheduler::shutdown);
        }
        if (database != null) {
            quietly(() -> database.close(Math.max(1, config.get().storage().getLong("storage.shutdown-timeout-seconds", 10)) * 1000));
        }
    }
}
