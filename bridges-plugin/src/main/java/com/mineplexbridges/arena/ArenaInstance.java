package com.mineplexbridges.arena;

import com.mineplexbridges.combat.CombatTracker;
import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.game.Countdown;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.game.GameStateMachine;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.storage.MatchRecord;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/** State of one arena. Everything that belongs to a single match is created anew in {@link #clearMatch()}. */
public final class ArenaInstance {

    public final ArenaDefinition definition;
    public final GameStateMachine machine;
    private Ruleset rules;
    private Stage stage;
    private Stage nextStage;
    private boolean loadingStage;

    public Countdown countdown;
    private final Map<UUID, Participant> participants = new LinkedHashMap<>();
    private final Set<UUID> spectators = new LinkedHashSet<>();
    private final List<GameTeam> teams = new ArrayList<>();
    private final Map<UUID, String> votes = new HashMap<>();
    private CombatTracker combat;

    public UUID matchId;
    public long startedAt;
    public int elapsed;
    public boolean test;
    public boolean forced;
    public boolean regionsOpen;
    public boolean firstBlood;
    public boolean voteClosed;
    public int winner = -1;
    public double borderRadius;
    public final List<MatchRecord.Event> events = new ArrayList<>();
    /** Blocks placed by players; mining them again gives no ore statistics or bonus. */
    public final Set<Long> placed = new HashSet<>();
    public final Set<Long> placedWater = new HashSet<>();
    /** Blocks that belong to a finished bridge. */
    public final Set<Long> bridgeBlocks = new HashSet<>();
    /** Every column a bridge will occupy; containers are not allowed there. */
    public final Set<Long> bridgeFootprint = new HashSet<>();

    public ArenaInstance(ArenaDefinition definition, Ruleset rules, Logger logger) {
        this.definition = definition;
        this.rules = rules;
        this.machine = new GameStateMachine(definition.id, logger);
        clearMatch();
    }

    public void clearMatch() {
        participants.clear();
        spectators.clear();
        votes.clear();
        teams.clear();
        for (int i = 0; i < rules.teams; i++) {
            teams.add(new GameTeam(i, rules.colors.get(i)));
        }
        countdown = new Countdown(rules.announceAt);
        combat = new CombatTracker(15_000, System::currentTimeMillis);
        matchId = UUID.randomUUID();
        startedAt = 0;
        elapsed = 0;
        test = false;
        forced = false;
        regionsOpen = false;
        firstBlood = false;
        voteClosed = false;
        winner = -1;
        borderRadius = 0;
        events.clear();
        placed.clear();
        placedWater.clear();
        bridgeBlocks.clear();
        bridgeFootprint.clear();
    }

    public void combatWindow(long millis) {
        combat = new CombatTracker(millis, System::currentTimeMillis);
    }

    public String id() {
        return definition.id;
    }

    public GameState state() {
        return machine.state();
    }

    public Ruleset rules() {
        return rules;
    }

    /** Only while nobody is playing. */
    public void rules(Ruleset value) {
        if (state().isPlaying() || state() == GameState.ENDING) {
            throw new IllegalStateException("Rules of a running match cannot change");
        }
        rules = value;
    }

    public Stage stage() {
        return stage;
    }

    public void stage(Stage value) {
        stage = value;
    }

    public Stage nextStage() {
        return nextStage;
    }

    public void nextStage(Stage value) {
        nextStage = value;
    }

    public boolean isLoadingStage() {
        return loadingStage;
    }

    public void loadingStage(boolean value) {
        loadingStage = value;
    }

    public MapMetadata meta() {
        return stage.meta();
    }

    public boolean isJoinable() {
        return definition.enabled && stage != null && state().isJoinable() && participants.size() < rules.maximumPlayers();
    }

    public CombatTracker combat() {
        return combat;
    }

    public Map<UUID, String> votes() {
        return votes;
    }

    public List<GameTeam> teams() {
        return teams;
    }

    public GameTeam team(Participant participant) {
        return participant.team < 0 ? null : teams.get(participant.team);
    }

    public Collection<Participant> participants() {
        return participants.values();
    }

    public Participant participant(UUID id) {
        return participants.get(id);
    }

    public Map<UUID, Participant> participantMap() {
        return participants;
    }

    public Set<UUID> spectators() {
        return spectators;
    }

    /** Everyone who currently sees this arena: players, eliminated players and guests. */
    public List<Player> audience() {
        List<Player> list = new ArrayList<>();
        for (Participant participant : participants.values()) {
            Player player = participant.player();
            if (player != null) {
                list.add(player);
            }
        }
        for (UUID id : spectators) {
            Player player = org.bukkit.Bukkit.getPlayer(id);
            if (player != null && !list.contains(player)) {
                list.add(player);
            }
        }
        return list;
    }

    public List<Participant> alive() {
        return participants.values().stream().filter(Participant::isAlive).toList();
    }

    public List<GameTeam> livingTeams() {
        return teams.stream().filter(team -> team.alive() > 0).toList();
    }

    public void log(String type, UUID actor, UUID target) {
        if (events.size() < 5000) {
            events.add(new MatchRecord.Event(type, actor, target, startedAt == 0 ? 0 : (int) ((System.currentTimeMillis() - startedAt) / 1000)));
        }
    }

    // ---------------------------------------------------------------- regions

    public static long key(int x, int y, int z) {
        return (long) (x & 0x3FFFFFF) << 38 | (long) (z & 0x3FFFFFF) << 12 | y & 0xFFF;
    }

    public static long key(Block block) {
        return key(block.getX(), block.getY(), block.getZ());
    }

    public boolean isHere(Location location) {
        return stage != null && location.getWorld() == stage.world() && meta().bounds.contains(location.getX(), location.getY(), location.getZ());
    }

    public int islandAt(double x, double y, double z) {
        for (MapMetadata.Region region : meta().teamIslands) {
            if (region.contains(x, y, z)) {
                return region.team();
            }
        }
        return -1;
    }

    public boolean inCenter(double x, double y, double z) {
        return meta().centralIsland != null && meta().centralIsland.contains(x, y, z);
    }

    /** Whether a living player of this team may be here in the current phase. */
    public boolean mayStand(int team, Location location) {
        if (location.getWorld() != stage.world()) {
            return false;
        }
        double x = location.getX();
        double z = location.getZ();
        // Height is checked by the void rule, not here.
        double y = Math.max(meta().bounds.minY(), Math.min(meta().bounds.maxY(), location.getY()));
        if (regionsOpen) {
            return meta().bounds.contains(x, y, z);
        }
        return islandAt(x, y, z) == team;
    }

    public boolean isProtected(int x, int y, int z) {
        for (MapMetadata.Region region : meta().protectedRegions) {
            if (region.contains(x + 0.5, y, z + 0.5)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a team may change this block now. */
    public boolean mayBuild(int team, int x, int y, int z) {
        if (!state().isPlaying() || !meta().bounds.contains(x + 0.5, y, z + 0.5) || isProtected(x, y, z)) {
            return false;
        }
        if (!rules.bridgesDestroyable && bridgeBlocks.contains(key(x, y, z))) {
            return false;
        }
        return regionsOpen || islandAt(x + 0.5, y, z + 0.5) == team;
    }

    public int buildLimit() {
        return (int) meta().teamSpawns.get(0).get(0).y() + rules.buildHeight;
    }

    public boolean isSafeWater(int x, int y, int z) {
        for (MapMetadata.Region region : meta().safeWater) {
            if (region.contains(x + 0.5, y, z + 0.5)) {
                return true;
            }
        }
        return false;
    }

    public Location spawn(Participant participant) {
        List<MapMetadata.Point> points = meta().teamSpawns.get(participant.team);
        int index = Math.max(0, teams.get(participant.team).members.indexOf(participant));
        return stage.at(points.get(index % points.size()));
    }
}
