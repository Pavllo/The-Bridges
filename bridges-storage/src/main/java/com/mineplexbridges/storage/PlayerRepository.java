package com.mineplexbridges.storage;

import com.mineplexbridges.economy.LevelCurve;
import com.mineplexbridges.economy.RewardRules;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.statistics.Stat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** All SQL used by the plugin. Values are always bound as parameters; only enum-derived column names are concatenated. */
public final class PlayerRepository {

    public enum PurchaseResult { SUCCESS, INSUFFICIENT, ALREADY_OWNED }

    public record Purchase(PurchaseResult result, long balance) { }

    public record Ranked(String name, long value) { }

    public record Transaction(long amount, long balanceAfter, String reason, long createdAt) { }

    private final DatabaseManager database;
    private final long startingBalance;

    public PlayerRepository(DatabaseManager database, long startingBalance) {
        this.database = database;
        this.startingBalance = Math.max(0, startingBalance);
    }

    private String insertIgnore() {
        return database.isSqlite() ? "INSERT OR IGNORE INTO " : "INSERT IGNORE INTO ";
    }

    private String upsert(String key, String... columns) {
        StringBuilder sql = new StringBuilder(database.isSqlite() ? " ON CONFLICT (" + key + ") DO UPDATE SET " : " ON DUPLICATE KEY UPDATE ");
        for (int i = 0; i < columns.length; i++) {
            sql.append(i == 0 ? "" : ", ").append(columns[i]).append(database.isSqlite() ? " = excluded." + columns[i] : " = VALUES(" + columns[i] + ")");
        }
        return sql.toString();
    }

    private static int update(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, values);
            return statement.executeUpdate();
        }
    }

    private static void bind(PreparedStatement statement, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            statement.setObject(i + 1, values[i] instanceof UUID uuid ? uuid.toString() : values[i]);
        }
    }

    // ---------------------------------------------------------------- profiles

    public CompletableFuture<PlayerProfile> load(UUID id, String name, String defaultLanguage) {
        return database.transaction(connection -> {
            long now = System.currentTimeMillis();
            update(connection, insertIgnore() + "players (uuid, username, first_seen, last_seen, coins, language) VALUES (?, ?, ?, ?, ?, ?)",
                    id, name, now, now, startingBalance, defaultLanguage);
            update(connection, insertIgnore() + "player_statistics (uuid) VALUES (?)", id);
            update(connection, "UPDATE players SET username = ?, last_seen = ? WHERE uuid = ?", name, now, id);
            return read(connection, id).orElseThrow(() -> new SQLException("Profile vanished while loading"));
        });
    }

    public CompletableFuture<Optional<PlayerProfile>> find(String name) {
        return database.submit(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT uuid FROM players WHERE LOWER(username) = LOWER(?) ORDER BY last_seen DESC LIMIT 1")) {
                statement.setString(1, name);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? read(connection, UUID.fromString(result.getString(1))) : Optional.empty();
                }
            }
        });
    }

    private static Optional<PlayerProfile> read(Connection connection, UUID id) throws SQLException {
        PlayerProfile profile;
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM players p JOIN player_statistics s ON s.uuid = p.uuid WHERE p.uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                profile = new PlayerProfile(id, row.getString("username"), row.getString("language"));
                profile.coins(row.getLong("coins"));
                profile.experience(row.getLong("experience"));
                profile.selectedKit(row.getString("selected_kit"));
                profile.firstSeen(row.getLong("first_seen"));
                profile.lastSeen(row.getLong("last_seen"));
                profile.lastWinDay(row.getString("last_win_day"));
                for (Stat stat : Stat.values()) {
                    profile.stat(stat, row.getLong(stat.column()));
                }
            }
        }
        each(connection, "SELECT kit, expires_at FROM player_kits WHERE uuid = ?", id, row -> profile.kits().put(row.getString(1), row.getLong(2)));
        each(connection, "SELECT cosmetic FROM player_cosmetics WHERE uuid = ?", id, row -> profile.cosmetics().add(row.getString(1)));
        each(connection, "SELECT setting, setting_value FROM player_settings WHERE uuid = ?", id, row -> profile.settings().put(row.getString(1), row.getString(2)));
        each(connection, "SELECT achievement FROM player_achievements WHERE uuid = ?", id, row -> profile.achievements().add(row.getString(1)));
        each(connection, "SELECT quest, period_key, progress, claimed FROM player_quests WHERE uuid = ?", id, row -> profile.quests().put(row.getString(1),
                new PlayerProfile.QuestProgress(row.getString(2), row.getLong(3), row.getInt(4) == 1)));
        profile.takeDirty();
        return Optional.of(profile);
    }

    @FunctionalInterface
    private interface RowReader {
        void read(ResultSet row) throws SQLException;
    }

    private static void each(Connection connection, String sql, UUID id, RowReader reader) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id.toString());
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    reader.read(row);
                }
            }
        }
    }

    /** Saves preferences. Balances, statistics and purchases are written by their own operations and never overwritten here. */
    public CompletableFuture<Void> savePreferences(PlayerProfile profile) {
        Map<String, String> settings = new HashMap<>(profile.settings());
        String kit = profile.selectedKit();
        String language = profile.language();
        long seen = profile.lastSeen();
        return database.transaction(connection -> {
            update(connection, "UPDATE players SET selected_kit = ?, language = ?, last_seen = ? WHERE uuid = ?", kit, language, seen, profile.id());
            for (Map.Entry<String, String> entry : settings.entrySet()) {
                update(connection, "INSERT INTO player_settings (uuid, setting, setting_value) VALUES (?, ?, ?)" + upsert("uuid, setting", "setting_value"),
                        profile.id(), entry.getKey(), entry.getValue());
            }
            return null;
        });
    }

    // ---------------------------------------------------------------- economy

    private long balance(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT coins FROM players WHERE uuid = ?" + (database.isSqlite() ? "" : " FOR UPDATE"))) {
            statement.setString(1, id.toString());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    throw new SQLException("Unknown player " + id);
                }
                return row.getLong(1);
            }
        }
    }

    /** Adds or removes coins once per key. Returns the new balance, or empty if the key was used before or funds are missing. */
    public CompletableFuture<Optional<Long>> change(UUID id, long amount, String reason, String key) {
        return database.transaction(connection -> applyChange(connection, id, amount, reason, key));
    }

    private Optional<Long> applyChange(Connection connection, UUID id, long amount, String reason, String key) throws SQLException {
        long current = balance(connection, id);
        long next;
        try {
            next = Math.addExact(current, amount);
        } catch (ArithmeticException e) {
            return Optional.empty();
        }
        if (next < 0) {
            return Optional.empty();
        }
        int inserted = update(connection, insertIgnore() + "economy_transactions (transaction_key, uuid, amount, balance_after, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                key, id, amount, next, reason, System.currentTimeMillis());
        if (inserted == 0) {
            return Optional.empty();
        }
        update(connection, "UPDATE players SET coins = ? WHERE uuid = ?", next, id);
        return Optional.of(next);
    }

    public CompletableFuture<Long> setBalance(UUID id, long value, String reason) {
        if (value < 0) {
            throw new IllegalArgumentException("Balance cannot be negative");
        }
        return database.transaction(connection -> {
            long current = balance(connection, id);
            applyChange(connection, id, value - current, reason, "set:" + UUID.randomUUID());
            return value;
        });
    }

    /** Pays and grants in one transaction, so a double click or a second server can never charge twice. */
    public CompletableFuture<Purchase> purchase(UUID id, boolean kit, String item, long price, long expiresAt) {
        if (price < 0) {
            throw new IllegalArgumentException("Price cannot be negative");
        }
        return database.transaction(connection -> {
            long current = balance(connection, id);
            long now = System.currentTimeMillis();
            if (kit) {
                update(connection, "DELETE FROM player_kits WHERE uuid = ? AND kit = ? AND expires_at > 0 AND expires_at <= ?", id, item, now);
            }
            if (exists(connection, kit ? "SELECT 1 FROM player_kits WHERE uuid = ? AND kit = ?" : "SELECT 1 FROM player_cosmetics WHERE uuid = ? AND cosmetic = ?", id, item)) {
                return new Purchase(PurchaseResult.ALREADY_OWNED, current);
            }
            if (current < price) {
                return new Purchase(PurchaseResult.INSUFFICIENT, current);
            }
            if (kit) {
                update(connection, "INSERT INTO player_kits (uuid, kit, expires_at) VALUES (?, ?, ?)", id, item, expiresAt);
            } else {
                update(connection, "INSERT INTO player_cosmetics (uuid, cosmetic, acquired_at) VALUES (?, ?, ?)", id, item, now);
            }
            Optional<Long> balance = applyChange(connection, id, -price, (kit ? "kit:" : "cosmetic:") + item, "buy:" + UUID.randomUUID());
            return new Purchase(PurchaseResult.SUCCESS, balance.orElseThrow(() -> new SQLException("Payment was refused")));
        });
    }

    private static boolean exists(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, values);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    public CompletableFuture<List<Transaction>> history(UUID id, int limit) {
        return database.submit(connection -> {
            List<Transaction> list = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT amount, balance_after, reason, created_at FROM economy_transactions WHERE uuid = ? ORDER BY id DESC LIMIT ?")) {
                statement.setString(1, id.toString());
                statement.setInt(2, limit);
                try (ResultSet row = statement.executeQuery()) {
                    while (row.next()) {
                        list.add(new Transaction(row.getLong(1), row.getLong(2), row.getString(3), row.getLong(4)));
                    }
                }
            }
            return list;
        });
    }

    // ---------------------------------------------------------------- matches

    /**
     * Stores a match, its statistics and its rewards in one transaction. The match id is the primary key, so running
     * this twice changes nothing the second time and returns an empty map.
     */
    public CompletableFuture<Map<UUID, MatchRecord.Payout>> finishMatch(MatchRecord match, RewardRules rules, LevelCurve curve, String today) {
        return database.transaction(connection -> {
            Map<UUID, MatchRecord.Payout> payouts = new HashMap<>();
            int inserted = update(connection, insertIgnore() + "matches (match_id, arena, map, mode, started_at, ended_at, winner_team) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    match.matchId(), match.arena(), match.map(), match.mode(), match.startedAt(), match.endedAt(), match.winnerTeam());
            if (inserted == 0) {
                return payouts;
            }
            List<MatchRecord.Participant> ordered = new ArrayList<>(match.participants());
            ordered.sort(java.util.Comparator.comparing(MatchRecord.Participant::player));
            for (MatchRecord.Participant p : ordered) {
                long coinsBefore = balance(connection, p.player());
                boolean firstWin = p.won() && !exists(connection, "SELECT 1 FROM players WHERE uuid = ? AND last_win_day = ?", p.player(), today);
                RewardRules.Result reward = rules.calculate(p.won(), p.kills(), p.assists(), firstWin, p.secondsPlayed());
                StringBuilder sql = new StringBuilder("UPDATE player_statistics SET ");
                List<Object> values = new ArrayList<>();
                for (Map.Entry<Stat, Long> entry : p.stats().entrySet()) {
                    sql.append(values.isEmpty() ? "" : ", ").append(entry.getKey().column()).append(" = ").append(entry.getKey().column()).append(" + ?");
                    values.add(entry.getValue());
                }
                if (!values.isEmpty()) {
                    values.add(p.player());
                    update(connection, sql.append(" WHERE uuid = ?").toString(), values.toArray());
                }
                long coins = coinsBefore;
                if (reward.coins() > 0) {
                    coins = applyChange(connection, p.player(), reward.coins(), "match", "match:" + match.matchId() + ":" + p.player()).orElse(coinsBefore);
                }
                long experience;
                try (PreparedStatement statement = connection.prepareStatement("SELECT experience FROM players WHERE uuid = ?")) {
                    statement.setString(1, p.player().toString());
                    try (ResultSet row = statement.executeQuery()) {
                        row.next();
                        experience = row.getLong(1) + reward.xp();
                    }
                }
                update(connection, "UPDATE players SET experience = ?, level = ? WHERE uuid = ?", experience, curve.level(experience), p.player());
                if (p.won() && reward.coins() > 0) {
                    update(connection, "UPDATE players SET last_win_day = ? WHERE uuid = ?", today, p.player());
                }
                update(connection, "INSERT INTO match_participants (match_id, uuid, team, kit, won, kills, deaths, assists, coins) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        match.matchId(), p.player(), p.team(), p.kit(), p.won() ? 1 : 0, p.kills(), p.deaths(), p.assists(), reward.coins());
                payouts.put(p.player(), new MatchRecord.Payout(coins - coinsBefore, reward.xp(), coins, experience, firstWin && reward.coins() > 0));
            }
            int sequence = 0;
            for (MatchRecord.Event event : match.events()) {
                update(connection, "INSERT INTO match_events (match_id, sequence, event_type, actor, target, seconds) VALUES (?, ?, ?, ?, ?, ?)",
                        match.matchId(), sequence++, event.type(), event.actor(), event.target(), event.seconds());
            }
            return payouts;
        });
    }

    // ---------------------------------------------------------------- achievements and quests

    public record Definition(String id, String period, Stat stat, long target, long reward) { }

    /** Mirrors the configured definitions, so external tools can read them next to the progress. */
    public CompletableFuture<Void> syncDefinitions(Collection<Definition> achievements, Collection<Definition> quests) {
        return database.transaction(connection -> {
            update(connection, "DELETE FROM achievements");
            for (Definition d : achievements) {
                update(connection, "INSERT INTO achievements (id, statistic, target, reward) VALUES (?, ?, ?, ?)", d.id(), d.stat().name(), d.target(), d.reward());
            }
            update(connection, "DELETE FROM quests");
            for (Definition d : quests) {
                update(connection, "INSERT INTO quests (id, period, statistic, target, reward) VALUES (?, ?, ?, ?, ?)", d.id(), d.period(), d.stat().name(), d.target(), d.reward());
            }
            return null;
        });
    }

    /** Unlocks once and pays the reward in the same transaction. Empty when it was already unlocked. */
    public CompletableFuture<Optional<Long>> unlockAchievement(UUID id, String achievement, long reward) {
        return database.transaction(connection -> {
            if (update(connection, insertIgnore() + "player_achievements (uuid, achievement, unlocked_at) VALUES (?, ?, ?)", id, achievement, System.currentTimeMillis()) == 0) {
                return Optional.empty();
            }
            return reward > 0 ? applyChange(connection, id, reward, "achievement:" + achievement, "achievement:" + achievement + ":" + id) : Optional.of(balance(connection, id));
        });
    }

    public CompletableFuture<Void> saveQuest(UUID id, String quest, PlayerProfile.QuestProgress progress) {
        return database.submit(connection -> {
            update(connection, "INSERT INTO player_quests (uuid, quest, period_key, progress, claimed) VALUES (?, ?, ?, ?, ?)"
                    + upsert("uuid, quest", "period_key", "progress", "claimed"), id, quest, progress.period(), progress.progress(), progress.claimed() ? 1 : 0);
            return null;
        });
    }

    /** Pays a finished quest once per period. */
    public CompletableFuture<Optional<Long>> claimQuest(UUID id, String quest, String period, long target, long reward) {
        return database.transaction(connection -> {
            int changed = update(connection, "UPDATE player_quests SET claimed = 1 WHERE uuid = ? AND quest = ? AND period_key = ? AND claimed = 0 AND progress >= ?",
                    id, quest, period, target);
            return changed == 0 ? Optional.empty() : applyChange(connection, id, reward, "quest:" + quest, "quest:" + quest + ":" + period + ":" + id);
        });
    }

    // ---------------------------------------------------------------- leaderboards

    public CompletableFuture<List<Ranked>> top(String category, int limit) {
        String column = switch (category) {
            case "coins" -> "p.coins";
            case "level" -> "p.experience";
            default -> "s." + Stat.valueOf(category.toUpperCase(java.util.Locale.ROOT)).column();
        };
        String shown = category.equals("level") ? "p.level" : column;
        return database.submit(connection -> {
            List<Ranked> list = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("SELECT p.username, " + shown + " FROM players p JOIN player_statistics s ON s.uuid = p.uuid WHERE "
                    + column + " > 0 ORDER BY " + column + " DESC, p.username ASC LIMIT ?")) {
                statement.setInt(1, limit);
                try (ResultSet row = statement.executeQuery()) {
                    while (row.next()) {
                        list.add(new Ranked(row.getString(1), row.getLong(2)));
                    }
                }
            }
            return list;
        });
    }
}
