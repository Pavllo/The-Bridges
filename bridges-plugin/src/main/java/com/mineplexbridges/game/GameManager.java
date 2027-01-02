package com.mineplexbridges.game;

import com.mineplexbridges.abilities.AbilityManager;
import com.mineplexbridges.abilities.GadgetManager;
import com.mineplexbridges.api.event.BridgesActivatedEvent;
import com.mineplexbridges.api.event.BridgesGameEndEvent;
import com.mineplexbridges.api.event.BridgesGameStartEvent;
import com.mineplexbridges.api.event.BridgesPlayerEliminatedEvent;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.ArenaResetService;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.arena.Participant.Status;
import com.mineplexbridges.arena.Stage;
import com.mineplexbridges.bots.BotManager;
import com.mineplexbridges.bridges.BridgeManager;
import com.mineplexbridges.combat.CombatTracker;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.economy.RewardManager;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.lobby.HotbarService;
import com.mineplexbridges.lobby.LobbyManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.loot.LootManager;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.mining.MiningManager;
import com.mineplexbridges.platform.AttributeResolver;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.player.SavedState;
import com.mineplexbridges.spectator.SpectatorManager;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.team.TeamManager;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/** Runs the match flow of every arena: joining, phases, deaths, the result and the reset. */
public final class GameManager {

    /** Everything the match flow drives. */
    public record Services(ConfigManager config, ArenaManager arenas, ArenaResetService resets, MapService maps, TeamManager teams, KitManager kits,
                           AbilityManager abilities, GadgetManager gadgets, BridgeManager bridges, LootManager loot, MiningManager mining,
                           DeathmatchManager deathmatch, SpectatorManager spectators, LobbyManager lobby, HotbarService hotbar, RewardManager rewards,
                           CosmeticManager cosmetics, MessageService messages, Effects effects, AttributeResolver attributes, SchedulerAdapter scheduler,
                           Logger logger) { }

    public enum JoinResult { JOINED, NOT_JOINABLE, FULL, ALREADY_PLAYING }

    private static final Set<Integer> PREPARATION_NOTICES = Set.of(600, 300, 180, 120, 60, 30, 15, 10, 5, 4, 3, 2, 1);
    private static final int MAP_LOCK_SECONDS = 10;

    private final Services s;
    private final MessageService messages;
    private int second;
    private BotManager bots;

    public GameManager(Services services) {
        this.s = services;
        this.messages = services.messages();
    }

    /** The bots need the match flow and the match flow needs the bots. */
    public void connect(BotManager bots) {
        this.bots = bots;
    }

    // ---------------------------------------------------------------- joining and leaving

    public JoinResult join(Player player, ArenaInstance arena) {
        ArenaInstance current = s.arenas().of(player);
        if (current != null) {
            Participant old = current.participant(player.getUniqueId());
            if (old != null && old.isAlive() || current == arena) {
                return JoinResult.ALREADY_PLAYING;
            }
            detach(player);
        }
        if (!arena.definition.enabled || arena.stage() == null || !arena.state().isJoinable()) {
            return JoinResult.NOT_JOINABLE;
        }
        if (arena.participants().size() >= arena.rules().maximumPlayers()) {
            return JoinResult.FULL;
        }
        s.lobby().left(player);
        Participant participant = new Participant(player.getUniqueId(), player.getName());
        arena.participantMap().put(participant.id, participant);
        s.arenas().bind(participant.id, arena);
        participant.kit = s.kits().resolve(player, arena.rules());
        SavedState.reset(player, GameMode.ADVENTURE, s.attributes());
        player.teleport(arena.stage().at(arena.meta().waiting));
        s.hotbar().waiting(player, canVote(arena));
        messages.send(arena.audience(), "game.join", "player", player.getName(), "players", arena.participants().size(), "max", arena.rules().maximumPlayers());
        s.effects().sound(player, "entity.experience_orb.pickup", 0.6f, 1.2f);
        if (arena.participants().size() == arena.rules().maximumPlayers()) {
            arena.countdown.shorten(MAP_LOCK_SECONDS);
        }
        return JoinResult.JOINED;
    }

    public boolean canVote(ArenaInstance arena) {
        return !arena.voteClosed && s.arenas().usableMaps(arena).size() > 1;
    }

    public boolean vote(Player player, ArenaInstance arena, String map) {
        if (arena == null || !arena.state().isJoinable() || !canVote(arena) || !s.arenas().usableMaps(arena).contains(map) || arena.participant(player.getUniqueId()) == null) {
            return false;
        }
        arena.votes().put(player.getUniqueId(), map);
        return true;
    }

    /** Every match that is being played can be watched, whatever its mode and whoever plays in it. */
    public List<ArenaInstance> watchable() {
        return s.arenas().all().stream().filter(GameManager::isWatchable).toList();
    }

    public static boolean isWatchable(ArenaInstance arena) {
        return arena.stage() != null && arena.state().isPlaying();
    }

    /** Returns false when the match is over or the player still fights in one. */
    public boolean spectate(Player player, ArenaInstance arena) {
        if (!isWatchable(arena) || s.arenas().fighter(player) != null) {
            return false;
        }
        if (s.arenas().of(player) == arena && s.spectators().isSpectating(player)) {
            return true;
        }
        detach(player);
        s.lobby().left(player);
        arena.spectators().add(player.getUniqueId());
        s.arenas().bind(player.getUniqueId(), arena);
        s.spectators().start(player, arena, null);
        s.spectators().hideFrom(player, arena);
        return true;
    }

    /** Leaves on purpose. During a match this is a defeat without rewards. */
    public boolean leave(Player player) {
        if (s.arenas().of(player) == null) {
            return false;
        }
        detach(player);
        s.lobby().send(player);
        return true;
    }

    /** Takes a player out of their arena without sending them anywhere. */
    private void detach(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena == null) {
            return;
        }
        UUID id = player.getUniqueId();
        Participant participant = arena.participant(id);
        if (s.spectators().isSpectating(player)) {
            s.spectators().stop(player);
        }
        if (participant != null && participant.isAlive() && arena.state().isPlaying()) {
            dropBelongings(player, participant);
            participant.quit = true;
            eliminate(arena, participant, arena.combat().resolve(id), player.getLocation());
        }
        if (participant != null) {
            participant.status = Status.GONE;
            if (arena.state().isJoinable()) {
                arena.participantMap().remove(id);
                arena.votes().remove(id);
                messages.send(arena.audience(), "game.leave", "player", player.getName(), "players", arena.participants().size(), "max", arena.rules().maximumPlayers());
            }
        }
        arena.spectators().remove(id);
        s.arenas().bind(id, null);
        s.abilities().clear(id);
        SavedState.reset(player, GameMode.ADVENTURE, s.attributes());
        checkEnd(arena);
    }

    // ---------------------------------------------------------------- disconnecting

    public void quit(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena == null) {
            return;
        }
        Participant participant = arena.participant(player.getUniqueId());
        var general = s.config().get().general();
        if (participant == null || !participant.isAlive() || !general.getBoolean("reconnect.enabled", true)) {
            detach(player);
            return;
        }
        boolean fighting = arena.state().isCombat() && arena.combat().inCombat(participant.id);
        if (player.isDead() || fighting && general.getBoolean("reconnect.combat-log-is-death", true)) {
            messages.send(arena.audience(), "game.combat-log", "player", player.getName());
            detach(player);
            return;
        }
        participant.saved = SavedState.take(player);
        participant.disconnectedAt = System.currentTimeMillis();
        s.abilities().clear(participant.id);
        messages.send(arena.audience(), "game.disconnected", "player", player.getName(), "seconds", general.getInt("reconnect.reserve-seconds", 120));
        checkEnd(arena);
    }

    /** Puts a returning player back. Returns false when there is no reserved slot. */
    public boolean reconnect(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        if (participant == null || participant.saved == null || !participant.isAlive() || !arena.state().isPlaying()) {
            return false;
        }
        SavedState saved = participant.saved;
        participant.saved = null;
        participant.disconnectedAt = 0;
        SavedState.reset(player, GameMode.SURVIVAL, s.attributes());
        Location at = saved.location();
        player.teleport(at.getWorld() == arena.stage().world() && arena.mayStand(participant.team, at) ? at : arena.spawn(participant));
        saved.restore(player);
        participant.protectedUntil = System.currentTimeMillis() + arena.rules().protection * 1000L;
        s.abilities().spawned(player, participant);
        applyRules(arena, player);
        s.spectators().hideFrom(player, arena);
        messages.send(arena.audience(), "game.reconnected", "player", player.getName());
        return true;
    }

    private void expireReservations(ArenaInstance arena) {
        long limit = s.config().get().general().getLong("reconnect.reserve-seconds", 120) * 1000;
        for (Participant participant : arena.alive()) {
            if (participant.disconnectedAt > 0 && System.currentTimeMillis() - participant.disconnectedAt > limit) {
                SavedState saved = participant.saved;
                participant.saved = null;
                participant.quit = true;
                if (saved != null && saved.location().getWorld() == arena.stage().world()) {
                    for (ItemStack item : saved.contents()) {
                        if (item != null && !s.kits().isKitItem(item)) {
                            saved.location().getWorld().dropItemNaturally(saved.location(), item);
                        }
                    }
                }
                eliminate(arena, participant, arena.combat().resolve(participant.id), saved == null ? null : saved.location());
                participant.status = Status.GONE;
                s.arenas().bind(participant.id, null);
                checkEnd(arena);
            }
        }
    }

    // ---------------------------------------------------------------- the clock

    /** Once a second for all arenas. */
    public void tick() {
        second++;
        for (ArenaInstance arena : List.copyOf(s.arenas().all())) {
            try {
                tick(arena);
            } catch (RuntimeException e) {
                s.logger().log(java.util.logging.Level.SEVERE, "Arena " + arena.id() + " failed in " + arena.state() + " and is being reset", e);
                reset(arena);
            }
        }
        s.abilities().tick();
    }

    private void tick(ArenaInstance arena) {
        switch (arena.state()) {
            case WAITING -> {
                if (arena.stage() != null && !arena.participants().isEmpty() && (arena.participants().size() >= arena.rules().minimumPlayers || arena.forced)) {
                    arena.countdown.start(arena.forced ? Math.min(5, arena.rules().countdown) : arena.rules().countdown);
                    arena.machine.transition(GameState.STARTING);
                }
            }
            case STARTING -> tickStarting(arena);
            case PRE_GAME -> {
                running(arena);
                boolean over = arena.countdown.tick();
                int left = arena.countdown.remaining();
                if (over) {
                    activateBridges(arena);
                } else if (PREPARATION_NOTICES.contains(left)) {
                    announce(arena, "game.bridges-in", left);
                }
            }
            case BRIDGES_ACTIVATING -> {
                running(arena);
                boolean over = arena.countdown.tick();
                Ruleset rules = arena.rules();
                int needed = rules.bridgesAnimated ? rules.bridgeWarning + rules.bridgeAnimation : 1;
                if (arena.bridgeBlocks.isEmpty() && !s.bridges().isRunning(arena) && (over || arena.countdown.remaining() <= needed)) {
                    s.bridges().start(arena, () -> { });
                } else if (!arena.countdown.isRunning() && !s.bridges().isRunning(arena)) {
                    openRegions(arena);
                } else if (arena.countdown.remaining() > 0) {
                    for (Player player : arena.audience()) {
                        messages.actionBar(player, "game.bridges-actionbar", "seconds", arena.countdown.remaining());
                    }
                }
            }
            case BRIDGES_ACTIVE, DEATHMATCH -> tickCombat(arena);
            case ENDING -> {
                if (arena.countdown.tick() || arena.audience().isEmpty()) {
                    reset(arena);
                } else if (second % 2 == 0) {
                    celebrate(arena);
                }
            }
            case RESETTING -> { }
        }
    }

    private void running(ArenaInstance arena) {
        arena.elapsed++;
        expireReservations(arena);
        s.mining().tick(arena);
        s.bridges().regenerate(arena);
        s.spectators().keepInside(arena);
    }

    private void announce(ArenaInstance arena, String key, int seconds) {
        for (Player player : arena.audience()) {
            messages.send(player, key, "seconds", seconds, "time", com.mineplexbridges.utilities.Formats.clock(seconds));
            s.effects().sound(player, "block.note_block.hat", 0.8f, seconds <= 5 ? 1.6f : 1.1f);
        }
    }

    private void tickStarting(ArenaInstance arena) {
        if (arena.participants().size() < arena.rules().minimumPlayers && !arena.forced || arena.participants().isEmpty()) {
            arena.countdown.cancel();
            arena.machine.transition(GameState.WAITING);
            messages.send(arena.audience(), "game.countdown-cancelled");
            return;
        }
        int remaining = arena.countdown.remaining();
        if (remaining <= MAP_LOCK_SECONDS && !arena.voteClosed) {
            closeVote(arena);
        }
        if (arena.isLoadingStage() && remaining <= 1) {
            messages.send(arena.audience(), "game.loading-map");
            arena.countdown.set(3);
            return;
        }
        if (arena.countdown.tick()) {
            begin(arena);
            return;
        }
        if (arena.countdown.shouldAnnounce()) {
            int left = arena.countdown.remaining();
            announce(arena, "game.countdown", left);
            if (left <= 5) {
                arena.audience().forEach(player -> messages.title(player, "title.countdown", 1, "seconds", left));
            }
        }
    }

    private void closeVote(ArenaInstance arena) {
        arena.voteClosed = true;
        Map<String, Integer> count = new HashMap<>();
        arena.votes().values().forEach(map -> count.merge(map, 1, Integer::sum));
        String current = arena.meta().id;
        String winner = count.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue)).map(Map.Entry::getKey).orElse(current);
        if (count.getOrDefault(current, 0).equals(count.getOrDefault(winner, 0))) {
            winner = current;
        }
        String chosen = winner;
        messages.send(arena.audience(), "game.map-chosen", "map", s.maps().displayName(chosen));
        if (!chosen.equals(current)) {
            UUID match = arena.matchId;
            arena.loadingStage(true);
            s.scheduler().sync(s.resets().prepare(arena, chosen), stage -> {
                arena.loadingStage(false);
                if (arena.matchId.equals(match) && arena.state().isJoinable()) {
                    arena.nextStage(stage);
                } else {
                    s.resets().dispose(stage);
                }
            }, error -> arena.loadingStage(false));
        }
    }

    // ---------------------------------------------------------------- phases

    private void begin(ArenaInstance arena) {
        Stage old = null;
        if (arena.nextStage() != null) {
            old = arena.stage();
            arena.stage(arena.nextStage());
            arena.nextStage(null);
        }
        if (!arena.machine.transition(GameState.PRE_GAME)) {
            return;
        }
        Ruleset rules = arena.rules();
        arena.test |= arena.participants().size() < rules.minimumPlayers || arena.participants().stream().anyMatch(p -> p.bot);
        arena.startedAt = System.currentTimeMillis();
        arena.combatWindow(Math.max(1, s.config().get().general().getInt("combat.attribution-seconds", 15)) * 1000L);
        s.teams().assign(arena);
        s.bridges().prepare(arena);
        arena.countdown.start(rules.preparation);
        if (arena.stage().instance()) {
            arena.stage().world().setGameRule(GameRules.NATURAL_HEALTH_REGENERATION, rules.regeneration);
        }
        for (Participant participant : arena.participants()) {
            participant.status = Status.ALIVE;
            participant.startedAt = arena.startedAt;
            participant.lives = rules.lives;
            if (participant.bot) {
                bots.spawn(arena, participant);
                continue;
            }
            Player player = participant.player();
            if (player == null) {
                continue;
            }
            // The kit is checked again: a rented kit may have expired in the waiting lobby.
            participant.kit = s.kits().resolve(player, rules);
            spawn(arena, participant, player);
            messages.send(player, "game.start", "team", arena.team(participant).display(), "time", com.mineplexbridges.utilities.Formats.clock(rules.preparation),
                    "map", s.maps().displayName(arena.meta().id));
            messages.title(player, "title.start", 3, "team", arena.team(participant).display());
        }
        for (UUID id : List.copyOf(arena.participantMap().keySet())) {
            if (!arena.participant(id).bot && Bukkit.getPlayer(id) == null) {
                arena.participantMap().remove(id);
            }
        }
        spawnAnimals(arena);
        s.resets().dispose(old);
        arena.log("START", null, null);
        new BridgesGameStartEvent(arena.id(), arena.matchId, Set.copyOf(arena.participantMap().keySet()), arena.test).callEvent();
    }

    private void spawn(ArenaInstance arena, Participant participant, Player player) {
        SavedState.reset(player, GameMode.SURVIVAL, s.attributes());
        Location at = arena.spawn(participant);
        player.teleport(at);
        participant.lastSafe = at;
        participant.protectedUntil = System.currentTimeMillis() + arena.rules().protection * 1000L;
        s.kits().give(player, arena, participant);
        s.abilities().spawned(player, participant);
        applyRules(arena, player);
    }

    private void applyRules(ArenaInstance arena, Player player) {
        if (arena.rules().miningSpeed != 1) {
            s.attributes().apply(player, "block_break_speed", "mining_speed", arena.rules().miningSpeed - 1, true);
        }
    }

    private void spawnAnimals(ArenaInstance arena) {
        for (MapMetadata.Animal animal : arena.meta().animals) {
            NamespacedKey key = NamespacedKey.fromString(animal.type().toLowerCase(Locale.ROOT));
            EntityType type = key == null ? null : Registry.ENTITY_TYPE.get(key);
            if (type != null && type.getEntityClass() != null && LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
                Location at = new Location(arena.stage().world(), animal.x(), animal.y(), animal.z());
                arena.stage().world().spawnEntity(at, type);
            }
        }
    }

    /** Ends the preparation phase. Also used by the debug commands. */
    public boolean activateBridges(ArenaInstance arena) {
        return activateBridges(arena, arena.rules().activation);
    }

    private boolean activateBridges(ArenaInstance arena, int seconds) {
        if (!arena.machine.transition(GameState.BRIDGES_ACTIVATING)) {
            return false;
        }
        arena.countdown.start(seconds);
        for (Player player : arena.audience()) {
            messages.send(player, "game.bridge-warning", "seconds", seconds);
            messages.title(player, "title.bridges", 3);
            s.effects().sound(player, "event.raid.horn", 0.8f, 1);
        }
        return true;
    }

    private void openRegions(ArenaInstance arena) {
        if (!arena.machine.transition(GameState.BRIDGES_ACTIVE)) {
            return;
        }
        arena.regionsOpen = true;
        arena.elapsed = 0;
        s.loot().fill(arena);
        arena.log("BRIDGES", null, null);
        for (Player player : arena.audience()) {
            messages.send(player, "game.bridge-open");
            messages.title(player, "title.fight", 2);
            s.effects().sound(player, "entity.ender_dragon.growl", 0.5f, 1.2f);
        }
        new BridgesActivatedEvent(arena.id(), arena.matchId).callEvent();
        checkEnd(arena);
    }

    private void tickCombat(ArenaInstance arena) {
        running(arena);
        if (!arena.state().isCombat()) {
            return;
        }
        Ruleset rules = arena.rules();
        if (rules.lootRefill > 0 && arena.elapsed % rules.lootRefill == 0) {
            s.loot().fill(arena);
            messages.send(arena.audience(), "game.loot-refill");
        }
        int winner = s.deathmatch().tick(arena);
        if (winner >= 0) {
            end(arena, winner);
            return;
        }
        if (arena.state() == GameState.BRIDGES_ACTIVE && arena.elapsed >= rules.deathmatchAfter) {
            arena.machine.transition(GameState.DEATHMATCH);
            arena.log("DEATHMATCH", null, null);
            for (Player player : arena.audience()) {
                messages.send(player, "game.deathmatch");
                messages.title(player, "title.deathmatch", 3);
                s.effects().sound(player, "entity.wither.spawn", 0.4f, 1.2f);
                Participant participant = arena.participant(player.getUniqueId());
                if (rules.trackingCompass && participant != null && participant.isAlive()) {
                    player.getInventory().addItem(new ItemStack(Material.COMPASS));
                }
            }
        } else if (arena.elapsed >= rules.matchLimit) {
            end(arena, strongest(arena));
        }
        trackers(arena);
    }

    /** A held compass points to the nearest teammate, and to the nearest enemy during the deathmatch. */
    private void trackers(ArenaInstance arena) {
        for (Participant participant : arena.alive()) {
            Player player = participant.player();
            if (player == null || player.getInventory().getItemInMainHand().getType() != Material.COMPASS) {
                continue;
            }
            boolean enemies = arena.state() == GameState.DEATHMATCH && arena.rules().trackingCompass && !player.isSneaking();
            Player nearest = arena.alive().stream().filter(o -> o != participant && (o.team != participant.team) == enemies).map(Participant::player)
                    .filter(o -> o != null && o.getWorld() == player.getWorld())
                    .min(Comparator.comparingDouble(o -> o.getLocation().distanceSquared(player.getLocation()))).orElse(null);
            if (nearest != null) {
                player.setCompassTarget(nearest.getLocation());
                messages.actionBar(player, enemies ? "game.track-enemy" : "game.track-teammate", "player", nearest.getName(),
                        "distance", (int) nearest.getLocation().distance(player.getLocation()));
            }
        }
    }

    /** Most living players, then most kills; a tie is a draw. */
    private static int strongest(ArenaInstance arena) {
        Comparator<GameTeam> order = Comparator.comparingLong(GameTeam::alive).thenComparingLong(GameTeam::kills);
        List<GameTeam> teams = new ArrayList<>(arena.livingTeams());
        teams.sort(order.reversed());
        if (teams.isEmpty() || teams.size() > 1 && order.compare(teams.get(0), teams.get(1)) == 0) {
            return -1;
        }
        return teams.get(0).index;
    }

    // ---------------------------------------------------------------- deaths

    private void dropBelongings(Player player, Participant participant) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && !s.kits().isKitItem(item)) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            }
        }
        player.getInventory().clear();
    }

    /**
     * Handles a vanilla death.
     *
     * @return true when the inventory should be kept
     */
    public boolean died(Player player, ArenaInstance arena, Participant participant) {
        if (!participant.isAlive()) {
            return true;
        }
        CombatTracker.Result result = arena.combat().resolve(participant.id);
        s.abilities().clear(participant.id);
        if (!arena.regionsOpen && arena.rules().respawnInPreparation) {
            messages.send(player, "game.preparation-death");
            return arena.rules().keepInventory;
        }
        if (participant.lives > 0) {
            participant.lives--;
            credit(arena, participant, result, player.getLocation());
            messages.send(player, "game.life-lost", "lives", participant.lives);
            return false;
        }
        eliminate(arena, participant, result, player.getLocation());
        // The next tick, so the respawn is already under way when the match ends.
        s.scheduler().later(1, () -> checkEnd(arena));
        return false;
    }

    /**
     * The same rules for a bot.
     *
     * @return true when it comes back to life
     */
    public boolean botDied(ArenaInstance arena, Participant participant, Location at) {
        if (!participant.isAlive()) {
            return false;
        }
        CombatTracker.Result result = arena.combat().resolve(participant.id);
        if (!arena.regionsOpen && arena.rules().respawnInPreparation) {
            return true;
        }
        if (participant.lives > 0) {
            participant.lives--;
            credit(arena, participant, result, at);
            return true;
        }
        eliminate(arena, participant, result, at);
        s.scheduler().later(1, () -> checkEnd(arena));
        return false;
    }

    private void credit(ArenaInstance arena, Participant victim, CombatTracker.Result result, Location at) {
        victim.add(Stat.DEATHS, 1);
        Participant killer = result.killer() == null ? null : arena.participant(result.killer());
        if (killer == null || killer.team == victim.team) {
            messages.send(arena.audience(), "game.death", "player", victim.name, "team", arena.team(victim).display());
            arena.log("DEATH", null, victim.id);
            return;
        }
        killer.add(Stat.KILLS, 1);
        arena.log("KILL", killer.id, victim.id);
        if (!arena.firstBlood) {
            arena.firstBlood = true;
            messages.send(arena.audience(), "game.first-blood", "player", killer.name);
        }
        messages.send(arena.audience(), "game.kill." + result.cause().name().toLowerCase(Locale.ROOT), "player", victim.name, "killer", killer.name);
        for (UUID id : result.assists()) {
            Participant helper = arena.participant(id);
            if (helper != null && helper.team != victim.team) {
                helper.add(Stat.ASSISTS, 1);
                if (helper.player() != null) {
                    messages.actionBar(helper.player(), "game.assist", "player", victim.name);
                }
            }
        }
        Player player = killer.player();
        if (player != null) {
            s.effects().sound(player, "entity.experience_orb.pickup", 0.8f, 0.8f);
            if (at != null) {
                s.cosmetics().kill(player, at);
            }
            s.abilities().fire(player, com.mineplexbridges.config.AbilityDefinition.Trigger.KILL, victim.player());
        }
    }

    private void eliminate(ArenaInstance arena, Participant participant, CombatTracker.Result result, Location at) {
        if (!participant.isAlive()) {
            return;
        }
        participant.status = Status.OUT;
        participant.playedMillis = System.currentTimeMillis() - participant.startedAt;
        credit(arena, participant, result, at);
        arena.combat().forget(participant.id);
        GameTeam team = arena.team(participant);
        if (team.alive() == 0) {
            messages.send(arena.audience(), "game.team-eliminated", "team", team.display());
            arena.audience().forEach(player -> s.effects().sound(player, "entity.lightning_bolt.thunder", 0.4f, 1.2f));
        }
        new BridgesPlayerEliminatedEvent(arena.id(), arena.matchId, participant.id, result.killer()).callEvent();
    }

    /** Where a player appears after a vanilla death; the rest happens one tick later. */
    public Location respawn(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        if (participant == null || arena.stage() == null) {
            return s.lobby().spawn();
        }
        if (participant.isAlive() && arena.state().isPlaying()) {
            s.scheduler().later(1, () -> {
                if (player.isOnline() && participant.isAlive() && s.arenas().of(player) == arena) {
                    participant.lastSafe = arena.spawn(participant);
                    participant.protectedUntil = System.currentTimeMillis() + arena.rules().protection * 1000L;
                    if (arena.regionsOpen || !arena.rules().keepInventory) {
                        s.kits().give(player, arena, participant);
                    }
                    s.abilities().spawned(player, participant);
                    applyRules(arena, player);
                }
            });
            return arena.spawn(participant);
        }
        s.scheduler().later(1, () -> {
            if (player.isOnline() && s.arenas().of(player) == arena && participant.status == Status.OUT) {
                s.spectators().start(player, arena, null);
                messages.title(player, "title.eliminated", 3);
            }
        });
        return arena.stage().at(arena.meta().spectator);
    }

    public void checkEnd(ArenaInstance arena) {
        if (!arena.state().isPlaying()) {
            return;
        }
        List<GameTeam> living = arena.livingTeams();
        long started = arena.teams().stream().filter(team -> !team.members.isEmpty()).count();
        // A test with a single team keeps running until it is stopped or nobody is left.
        if (living.isEmpty() || living.size() == 1 && started > 1) {
            end(arena, living.isEmpty() ? -1 : living.get(0).index);
        }
    }

    // ---------------------------------------------------------------- the end

    /** Decides the match. The state machine allows this exactly once, so rewards cannot be paid twice. */
    public boolean end(ArenaInstance arena, int winner) {
        if (!arena.machine.transition(GameState.ENDING)) {
            return false;
        }
        arena.winner = winner;
        arena.log("END", null, null);
        arena.countdown.start(arena.rules().ending);
        s.gadgets().clear(arena);
        s.bridges().clear(arena);
        List<UUID> winners = winner < 0 ? List.of() : arena.teams().get(winner).members.stream().filter(m -> !m.quit).map(m -> m.id).toList();
        for (Participant participant : arena.participants()) {
            // Players still offline keep their result but lose the reserved slot.
            if (participant.disconnectedAt > 0) {
                participant.status = Status.GONE;
                participant.saved = null;
                s.arenas().bind(participant.id, null);
            }
        }
        for (Player player : arena.audience()) {
            boolean won = winners.contains(player.getUniqueId());
            if (winner < 0) {
                messages.title(player, "title.draw", 4);
            } else {
                messages.title(player, won ? "title.victory" : "title.defeat", 4, "team", arena.teams().get(winner).display());
            }
            player.setWorldBorder(null);
            s.effects().sound(player, won ? "ui.toast.challenge_complete" : "block.beacon.deactivate", 0.8f, 1);
            if (won) {
                s.cosmetics().victory(player);
            }
        }
        s.rewards().finish(arena, s.maps().displayName(arena.meta().id));
        new BridgesGameEndEvent(arena.id(), arena.matchId, winner, winners, arena.test).callEvent();
        return true;
    }

    private void celebrate(ArenaInstance arena) {
        if (arena.winner < 0) {
            return;
        }
        GameTeam team = arena.teams().get(arena.winner);
        team.members.stream().filter(Participant::isAlive).map(Participant::player).filter(java.util.Objects::nonNull).limit(5)
                .forEach(player -> s.effects().firework(player.getLocation().add(0, 1, 0), Color.fromRGB(team.color.rgb())));
    }

    /** Sends everyone to the lobby and rebuilds the arena. Works from every state, including after an error. */
    public void reset(ArenaInstance arena) {
        if (arena.state() == GameState.RESETTING) {
            return;
        }
        arena.machine.transition(GameState.RESETTING);
        List<Player> audience = arena.audience();
        s.gadgets().clear(arena);
        s.bridges().clear(arena);
        s.mining().clear(arena);
        s.deathmatch().clear(arena);
        bots.clear(arena);
        for (Participant participant : arena.participants()) {
            s.arenas().bind(participant.id, null);
            s.abilities().clear(participant.id);
        }
        for (UUID id : arena.spectators()) {
            s.arenas().bind(id, null);
        }
        for (Player player : audience) {
            s.spectators().stop(player);
            SavedState.reset(player, GameMode.ADVENTURE, s.attributes());
            s.lobby().send(player);
        }
        Stage stage = arena.stage();
        Stage next = arena.nextStage();
        arena.stage(null);
        arena.nextStage(null);
        arena.clearMatch();
        s.resets().dispose(stage);
        s.resets().dispose(next);
        if (arena.definition.enabled) {
            s.arenas().open(arena);
        }
    }

    /** Starts below the minimum. The match counts as a test and never pays rewards. */
    public boolean forceStart(ArenaInstance arena) {
        if (!arena.state().isJoinable() || arena.stage() == null || arena.participants().isEmpty()) {
            return false;
        }
        arena.forced = true;
        if (arena.participants().size() < arena.rules().minimumPlayers) {
            arena.test = true;
        }
        arena.countdown.shorten(5);
        return true;
    }

    /** Drops the bridges right away instead of after the remaining preparation time. The match becomes a test. */
    public boolean dropBridges(ArenaInstance arena) {
        Ruleset rules = arena.rules();
        int seconds = rules.bridgesAnimated ? Math.max(1, rules.bridgeAnimation) : 1;
        if (arena.state() == GameState.PRE_GAME) {
            activateBridges(arena, seconds);
        } else if (arena.state() == GameState.BRIDGES_ACTIVATING) {
            arena.countdown.shorten(seconds);
        } else {
            return false;
        }
        arena.test = true;
        return true;
    }

    /** Jumps to the end of the current phase. */
    public boolean skipPhase(ArenaInstance arena) {
        arena.test = true;
        return switch (arena.state()) {
            case WAITING -> forceStart(arena);
            case STARTING, PRE_GAME, BRIDGES_ACTIVATING, ENDING -> {
                arena.countdown.shorten(1);
                yield true;
            }
            case BRIDGES_ACTIVE -> {
                arena.elapsed = arena.rules().deathmatchAfter;
                yield true;
            }
            case DEATHMATCH -> end(arena, strongest(arena));
            case RESETTING -> false;
        };
    }

    /** Seconds left in the current phase, for scoreboards and boss bars. */
    public static int remaining(ArenaInstance arena) {
        return switch (arena.state()) {
            case BRIDGES_ACTIVE -> Math.max(0, arena.rules().deathmatchAfter - arena.elapsed);
            case DEATHMATCH -> Math.max(0, arena.rules().matchLimit - arena.elapsed);
            default -> arena.countdown.remaining();
        };
    }
}
