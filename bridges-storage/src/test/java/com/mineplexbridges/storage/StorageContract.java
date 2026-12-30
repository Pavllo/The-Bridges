package com.mineplexbridges.storage;

import com.mineplexbridges.economy.LevelCurve;
import com.mineplexbridges.economy.RewardRules;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.statistics.Stat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** The same behaviour is required from every database, so both test classes inherit these tests. */
abstract class StorageContract {

    static final Logger LOG = Logger.getLogger("storage-test");
    static final LevelCurve CURVE = new LevelCurve(100, 50, 100);

    DatabaseManager database;
    PlayerRepository repository;

    abstract StorageSettings settings() throws Exception;

    @BeforeEach
    void open() throws Exception {
        database = new DatabaseManager(settings(), LOG);
        database.open();
        repository = new PlayerRepository(database, 0);
    }

    @AfterEach
    void close() {
        if (database != null) {
            assertTrue(database.close(10_000));
        }
    }

    PlayerProfile player(String name) {
        return repository.load(UUID.randomUUID(), name, "hr").join();
    }

    @Test
    void profileSurvivesReload() {
        PlayerProfile profile = player("Ana");
        profile.language("en");
        profile.selectedKit("archer");
        profile.putSetting("particles", "off");
        profile.putSetting("particles", "low");
        repository.savePreferences(profile).join();
        repository.savePreferences(profile).join();
        PlayerProfile again = repository.load(profile.id(), "AnaNova", "hr").join();
        assertEquals("en", again.language());
        assertEquals("archer", again.selectedKit());
        assertEquals("low", again.setting("particles", ""));
        assertEquals("AnaNova", again.name());
        assertEquals(profile.id(), repository.find("ananova").join().orElseThrow().id());
        assertTrue(repository.find("' OR 1=1 --").join().isEmpty());
    }

    @Test
    void balanceNeverGoesNegativeOrOverflows() {
        UUID id = player("Ivo").id();
        assertEquals(Optional.of(50L), repository.change(id, 50, "test", "k1").join());
        assertTrue(repository.change(id, 50, "test", "k1").join().isEmpty(), "a key pays once");
        assertTrue(repository.change(id, -51, "test", "k2").join().isEmpty());
        assertTrue(repository.change(id, Long.MAX_VALUE, "test", "k3").join().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> repository.setBalance(id, -1, "test"));
        assertEquals(7L, repository.setBalance(id, 7, "admin").join());
        List<PlayerRepository.Transaction> history = repository.history(id, 10).join();
        assertEquals(List.of(-43L, 50L), history.stream().map(PlayerRepository.Transaction::amount).toList());
        assertEquals(7L, history.get(0).balanceAfter());
    }

    @Test
    void parallelPurchasesChargeOnce() {
        UUID id = player("Iva").id();
        repository.change(id, 1000, "test", "start").join();
        List<CompletableFuture<PlayerRepository.Purchase>> tries = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tries.add(repository.purchase(id, true, "archer", 400, 0));
        }
        long success = tries.stream().map(CompletableFuture::join).filter(p -> p.result() == PlayerRepository.PurchaseResult.SUCCESS).count();
        assertEquals(1, success);
        assertEquals(PlayerRepository.PurchaseResult.SUCCESS, repository.purchase(id, false, "trail", 600, 0).join().result());
        assertEquals(PlayerRepository.PurchaseResult.INSUFFICIENT, repository.purchase(id, false, "title", 1, 0).join().result());
        PlayerProfile profile = repository.load(id, "Iva", "hr").join();
        assertEquals(0, profile.coins());
        assertTrue(profile.ownsKit("archer", System.currentTimeMillis()));
        assertTrue(profile.cosmetics().contains("trail"));
    }

    @Test
    void expiredKitsCanBeBoughtAgain() {
        UUID id = player("Eva").id();
        long past = System.currentTimeMillis() - 1;
        assertEquals(PlayerRepository.PurchaseResult.SUCCESS, repository.purchase(id, true, "bomber", 0, past).join().result());
        assertFalse(repository.load(id, "Eva", "hr").join().ownsKit("bomber", System.currentTimeMillis()));
        assertEquals(PlayerRepository.PurchaseResult.SUCCESS, repository.purchase(id, true, "bomber", 0, 0).join().result());
        assertEquals(PlayerRepository.PurchaseResult.ALREADY_OWNED, repository.purchase(id, true, "bomber", 0, 0).join().result());
    }

    @Test
    void matchIsPaidExactlyOnce() {
        PlayerProfile winner = player("Win");
        PlayerProfile loser = player("Lose");
        MatchRecord match = new MatchRecord(UUID.randomUUID(), "classic-1", "forest_kingdom", "classic", 1, 2, 0, List.of(
                new MatchRecord.Participant(winner.id(), 0, "archer", true, 2, 0, 1, 900, Map.of(Stat.WINS, 1L, Stat.KILLS, 2L, Stat.MATCHES, 1L)),
                new MatchRecord.Participant(loser.id(), 1, null, false, 0, 1, 0, 900, Map.of(Stat.LOSSES, 1L, Stat.DEATHS, 1L, Stat.MATCHES, 1L))),
                List.of(new MatchRecord.Event("KILL", winner.id(), loser.id(), 700)));
        CompletableFuture<Map<UUID, MatchRecord.Payout>> first = repository.finishMatch(match, RewardRules.DEFAULT, CURVE, "2026-12-30");
        CompletableFuture<Map<UUID, MatchRecord.Payout>> second = repository.finishMatch(match, RewardRules.DEFAULT, CURVE, "2026-12-30");
        assertEquals(2, first.join().size() + second.join().size());
        PlayerProfile stored = repository.load(winner.id(), "Win", "hr").join();
        assertEquals(150 + 25 + 100 + 30 + 5, stored.coins());
        assertEquals(1, stored.stat(Stat.WINS));
        assertEquals(2, stored.stat(Stat.KILLS));
        assertEquals(145, stored.experience());
        MatchRecord next = new MatchRecord(UUID.randomUUID(), "classic-1", "forest_kingdom", "classic", 3, 4, 0,
                List.of(new MatchRecord.Participant(winner.id(), 0, null, true, 0, 0, 0, 900, Map.of(Stat.WINS, 1L))), List.of());
        assertEquals(175, repository.finishMatch(next, RewardRules.DEFAULT, CURVE, "2026-12-30").join().get(winner.id()).coins(), "first win is daily");
        assertEquals("Win", repository.top("wins", 10).join().get(0).name());
        assertEquals(1, repository.top("deaths", 10).join().stream().filter(r -> r.name().equals("Lose")).count());
    }

    @Test
    void achievementsAndQuestsPayOnce() {
        UUID id = player("Kvest").id();
        assertEquals(Optional.of(50L), repository.unlockAchievement(id, "first_blood", 50).join());
        assertTrue(repository.unlockAchievement(id, "first_blood", 50).join().isEmpty());
        repository.saveQuest(id, "daily_wins", new PlayerProfile.QuestProgress("2026-12-30", 2, false)).join();
        assertTrue(repository.claimQuest(id, "daily_wins", "2026-12-30", 3, 80).join().isEmpty(), "unfinished");
        repository.saveQuest(id, "daily_wins", new PlayerProfile.QuestProgress("2026-12-30", 3, false)).join();
        assertEquals(Optional.of(130L), repository.claimQuest(id, "daily_wins", "2026-12-30", 3, 80).join());
        assertTrue(repository.claimQuest(id, "daily_wins", "2026-12-30", 3, 80).join().isEmpty());
        repository.saveQuest(id, "daily_wins", new PlayerProfile.QuestProgress("2026-12-31", 3, false)).join();
        assertEquals(Optional.of(210L), repository.claimQuest(id, "daily_wins", "2026-12-31", 3, 80).join());
    }

    @Test
    void migrationsRunOnce() throws Exception {
        int again = database.submit(c -> new MigrationManager(database.isSqlite() ? "sqlite" : "mysql", LOG).migrate(c)).join();
        assertEquals(0, again);
        var definition = new PlayerRepository.Definition("a", "", Stat.WINS, 1, 5);
        repository.syncDefinitions(List.of(definition), List.of(definition)).join();
        repository.syncDefinitions(List.of(definition), List.of(definition)).join();
    }

    @Test
    void failedTransactionRollsBack() {
        UUID id = player("Rolo").id();
        assertThrows(Exception.class, () -> database.transaction(c -> {
            try (var s = c.createStatement()) {
                s.executeUpdate("UPDATE players SET coins = 999 WHERE uuid = '" + id + "'");
            }
            throw new java.sql.SQLException("intentional failure for the rollback test");
        }).join());
        assertEquals(0, repository.load(id, "Rolo", "hr").join().coins());
    }
}
