package com.mineplexbridges;

import com.mineplexbridges.abilities.CooldownManager;
import com.mineplexbridges.bridges.BridgePattern;
import com.mineplexbridges.bridges.BridgeTimeline;
import com.mineplexbridges.combat.CombatTracker;
import com.mineplexbridges.economy.LevelCurve;
import com.mineplexbridges.economy.RewardRules;
import com.mineplexbridges.game.Countdown;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.game.GameStateMachine;
import com.mineplexbridges.matchmaking.ArenaCandidate;
import com.mineplexbridges.matchmaking.ArenaSelector;
import com.mineplexbridges.team.TeamBalancer;
import com.mineplexbridges.utilities.Formats;
import com.mineplexbridges.utilities.Plural;
import com.mineplexbridges.utilities.SafeNames;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class CoreRulesTest {

    private final AtomicLong clock = new AtomicLong(1_000_000);

    private static List<UUID> players(int count) {
        return IntStream.range(0, count).mapToObj(i -> new UUID(7, i)).toList();
    }

    @Test
    void fullMatchFlowIsAcceptedAndShortcutsAreRejected() {
        GameStateMachine machine = new GameStateMachine("test", Logger.getAnonymousLogger());
        List<GameState> seen = new ArrayList<>();
        machine.onChange((from, to) -> seen.add(to));
        assertFalse(machine.transition(GameState.BRIDGES_ACTIVE));
        assertEquals(GameState.WAITING, machine.state());
        List<GameState> flow = List.of(GameState.STARTING, GameState.PRE_GAME, GameState.BRIDGES_ACTIVATING, GameState.BRIDGES_ACTIVE,
                GameState.DEATHMATCH, GameState.ENDING, GameState.RESETTING, GameState.WAITING);
        flow.forEach(state -> assertTrue(machine.transition(state), state.name()));
        assertEquals(flow, seen);
        assertFalse(GameStateMachine.canTransition(GameState.ENDING, GameState.ENDING), "ending twice would pay twice");
        assertFalse(GameStateMachine.canTransition(GameState.DEATHMATCH, GameState.PRE_GAME));
    }

    @Test
    void countdownShortensButNeverLengthens() {
        Countdown countdown = new Countdown(Set.of(5, 1));
        countdown.start(30);
        countdown.shorten(60);
        assertEquals(30, countdown.remaining());
        countdown.shorten(6);
        assertFalse(countdown.tick());
        assertTrue(countdown.shouldAnnounce());
        int ticks = 0;
        while (!countdown.tick()) {
            ticks++;
        }
        assertEquals(4, ticks);
        assertFalse(countdown.tick(), "finishes only once");
    }

    @ParameterizedTest
    @CsvSource({"2,1,2", "2,2,3", "4,4,16", "4,10,40", "4,10,23", "4,15,59", "4,10,2"})
    void teamsAreBalancedForAnyPlayerCount(int teams, int capacity, int count) {
        for (int seed = 0; seed < 30; seed++) {
            List<UUID> all = players(count);
            Map<UUID, Integer> chosen = new HashMap<>();
            all.forEach(p -> chosen.put(p, 0));
            Map<UUID, Integer> result = new TeamBalancer(teams, capacity, 1, false).balance(all, chosen, List.of(), new Random(seed));
            assertEquals(count, result.size());
            int[] sizes = new int[teams];
            result.values().forEach(t -> sizes[t]++);
            assertTrue(IntStream.of(sizes).max().orElse(0) - IntStream.of(sizes).min().orElse(0) <= 1, List.of(sizes[0], sizes[1]).toString());
            assertTrue(IntStream.of(sizes).max().orElse(0) <= capacity);
        }
    }

    @Test
    void partiesStayTogetherUnlessTheyWouldLeaveNoOpponent() {
        List<UUID> all = players(12);
        Set<UUID> party = Set.copyOf(all.subList(0, 3));
        for (int seed = 0; seed < 30; seed++) {
            Map<UUID, Integer> result = new TeamBalancer(4, 4, 1, false).balance(all, Map.of(), List.of(party), new Random(seed));
            assertEquals(1, party.stream().map(result::get).distinct().count());
        }
        Map<UUID, Integer> alone = new TeamBalancer(2, 4, 1, false).balance(all.subList(0, 3), Map.of(), List.of(party), new Random(1));
        assertEquals(2, alone.values().stream().distinct().count());
    }

    @Test
    void stackingOneTeamIsRefused() {
        List<UUID> all = players(4);
        TeamBalancer balancer = new TeamBalancer(2, 4, 1, false);
        assertTrue(balancer.canChoose(Map.of(), all.get(0), 0));
        assertFalse(balancer.canChoose(Map.of(all.get(0), 0), all.get(1), 0));
        assertFalse(balancer.canChoose(Map.of(), all.get(0), 9));
    }

    @Test
    void killsAreCreditedOnceInsideTheWindow() {
        CombatTracker tracker = new CombatTracker(15_000, clock::get);
        List<UUID> p = players(3);
        tracker.record(p.get(0), p.get(1), CombatTracker.Cause.PROJECTILE, 4);
        clock.addAndGet(5_000);
        tracker.record(p.get(0), p.get(2), CombatTracker.Cause.KNOCKBACK, 0);
        assertTrue(tracker.inCombat(p.get(0)));
        CombatTracker.Result result = tracker.resolve(p.get(0));
        assertEquals(p.get(2), result.killer());
        assertEquals(List.of(p.get(1)), result.assists());
        assertNull(tracker.resolve(p.get(0)).killer());
        tracker.record(p.get(0), p.get(0), CombatTracker.Cause.EXPLOSION, 4);
        assertNull(tracker.resolve(p.get(0)).killer(), "own damage is no kill");
        tracker.record(p.get(0), p.get(1), CombatTracker.Cause.MELEE, 4);
        clock.addAndGet(15_001);
        assertNull(tracker.resolve(p.get(0)).killer());
    }

    @Test
    void cooldownBlocksUntilItEnds() {
        CooldownManager cooldowns = new CooldownManager(clock::get);
        UUID player = players(1).get(0);
        assertTrue(cooldowns.tryUse(player, "leap", 1_500));
        assertFalse(cooldowns.tryUse(player, "leap", 1_500));
        assertEquals(2, CooldownManager.seconds(cooldowns.remaining(player, "leap")));
        assertTrue(cooldowns.drainReady().isEmpty());
        clock.addAndGet(1_500);
        assertEquals(1, cooldowns.drainReady().size());
        assertTrue(cooldowns.tryUse(player, "leap", 1_500));
        cooldowns.clear(player);
        assertEquals(0, cooldowns.size());
    }

    @ParameterizedTest
    @EnumSource(BridgePattern.class)
    void everySliceAppearsExactlyOnce(BridgePattern pattern) {
        for (int slices : new int[] {1, 2, 7, 60, 200}) {
            BridgeTimeline timeline = new BridgeTimeline(pattern, slices, 100, 4);
            List<Integer> placed = new ArrayList<>();
            for (int tick = 0; tick < 100; tick++) {
                placed.addAll(timeline.due(tick));
            }
            assertTrue(timeline.finished());
            assertEquals(IntStream.range(0, slices).boxed().toList(), placed.stream().sorted().toList());
        }
    }

    @Test
    void rewardsFollowTheSpecificationAndResistFarming() {
        RewardRules rules = RewardRules.DEFAULT;
        assertEquals(150 + 25 + 100 + 3 * 15 + 2 * 5, rules.calculate(true, 3, 2, true, 600).coins());
        assertEquals(25, rules.calculate(false, 0, 0, true, 600).coins());
        assertEquals(0, rules.calculate(true, 40, 40, true, 10).coins(), "instant matches pay nothing");
        assertEquals(rules.calculate(true, 20, 0, false, 600), rules.calculate(true, 500, 0, false, 600));
    }

    @Test
    void levelsRiseWithExperience() {
        LevelCurve curve = new LevelCurve(100, 50, 5);
        assertEquals(1, curve.level(99));
        assertEquals(2, curve.level(100));
        assertEquals(3, curve.level(250));
        assertEquals(5, curve.level(Long.MAX_VALUE / 2));
        assertEquals(0.5, curve.progress(175), 1e-9);
    }

    @Test
    void matchmakingFillsTheArenaClosestToStarting() {
        List<ArenaCandidate> arenas = List.of(new ArenaCandidate("a", "classic", 0, 20, 40, true, 0), new ArenaCandidate("b", "classic", 12, 20, 40, true, 0),
                new ArenaCandidate("c", "classic", 39, 20, 40, true, 0), new ArenaCandidate("d", "duels", 1, 2, 2, true, 0), new ArenaCandidate("e", "classic", 30, 20, 40, false, 0));
        ArenaSelector selector = new ArenaSelector(false);
        assertEquals("c", selector.select(arenas, "classic", 1, 0).orElseThrow().id());
        assertEquals("b", selector.select(arenas, "classic", 3, 0).orElseThrow().id());
        assertTrue(selector.select(arenas, "duels", 2, 0).isEmpty());
        assertTrue(selector.select(arenas, "mega", 1, 0).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"1,sekunda", "2,sekunde", "4,sekunde", "5,sekundi", "11,sekundi", "12,sekundi", "21,sekunda", "22,sekunde", "111,sekundi", "0,sekundi"})
    void croatianPlurals(long amount, String expected) {
        assertEquals(expected, Plural.choose("hr", amount, "sekunda|sekunde|sekundi"));
    }

    @Test
    void numbersUseTheLanguageFormat() {
        assertEquals("12.500", Formats.number("hr", 12500));
        assertEquals("12,500", Formats.number("en", 12500));
        assertEquals("1,50", Formats.ratio("hr", 3, 2));
        assertEquals("3.00", Formats.ratio("en", 3, 0));
        assertEquals("1:00:05", Formats.clock(3605));
    }

    @ParameterizedTest
    @CsvSource({"../world", "..", "'a/b'", "'a\\b'", "C:", "'UPPER'", "''", "'a.b'"})
    void unsafeNamesAreRejected(String name) {
        assertFalse(SafeNames.isId(name));
        assertThrows(IllegalArgumentException.class, () -> SafeNames.requireId(name));
    }

    @Test
    void childPathsCannotEscape() throws IOException {
        Path root = Path.of("/srv/maps");
        assertEquals(root.resolve("x.yml"), SafeNames.child(root, "x.yml"));
        assertThrows(IOException.class, () -> SafeNames.child(root, "../x"));
        assertThrows(IOException.class, () -> SafeNames.child(root, "."));
        assertThrows(IOException.class, () -> SafeNames.child(root, "/etc/passwd"));
    }
}
