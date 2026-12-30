package com.mineplexbridges.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;

/** Applies numbered schema files once each, in order. */
public final class MigrationManager {

    private static final List<String> MIGRATIONS = List.of("V1__initial", "V2__match_lookup");

    private final String dialect;
    private final Logger logger;

    public MigrationManager(String dialect, Logger logger) {
        this.dialect = dialect;
        this.logger = logger;
    }

    public static int latestVersion() {
        return MIGRATIONS.size();
    }

    public int migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS schema_version (version INT PRIMARY KEY, description VARCHAR(64) NOT NULL, applied_at BIGINT NOT NULL)");
        }
        int current = 0;
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT MAX(version) FROM schema_version")) {
            if (result.next()) {
                current = result.getInt(1);
            }
        }
        if (current > MIGRATIONS.size()) {
            throw new SQLException("Database schema version " + current + " is newer than this plugin supports (" + MIGRATIONS.size() + ")");
        }
        for (int version = current + 1; version <= MIGRATIONS.size(); version++) {
            String name = MIGRATIONS.get(version - 1);
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                for (String sql : load(name).split(";\\s*(\\r?\\n|$)")) {
                    if (!sql.isBlank()) {
                        statement.executeUpdate(sql);
                    }
                }
                try (PreparedStatement insert = connection.prepareStatement("INSERT INTO schema_version (version, description, applied_at) VALUES (?, ?, ?)")) {
                    insert.setInt(1, version);
                    insert.setString(2, name);
                    insert.setLong(3, System.currentTimeMillis());
                    insert.executeUpdate();
                }
                connection.commit();
                logger.info("Applied database migration " + name);
            } catch (SQLException e) {
                connection.rollback();
                throw new SQLException("Migration " + name + " failed: " + e.getMessage(), e);
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        }
        return MIGRATIONS.size() - current;
    }

    private String load(String name) throws SQLException {
        try (InputStream in = MigrationManager.class.getResourceAsStream("/sql/" + dialect + "/" + name + ".sql")) {
            if (in == null) {
                throw new SQLException("Missing migration file " + dialect + "/" + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SQLException("Cannot read migration " + name, e);
        }
    }
}
