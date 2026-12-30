package com.mineplexbridges.storage;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.sql.DriverManager;

/** Runs against a real server when BRIDGES_TEST_DB_PORT is set; see docs/TESTING.md. */
@EnabledIfEnvironmentVariable(named = "BRIDGES_TEST_DB_PORT", matches = "\\d+")
class MariaDbStorageTest extends StorageContract {

    @Override
    StorageSettings settings() throws Exception {
        int port = Integer.parseInt(System.getenv("BRIDGES_TEST_DB_PORT"));
        String user = System.getenv().getOrDefault("BRIDGES_TEST_DB_USER", "bridges_test");
        String password = System.getenv().getOrDefault("BRIDGES_TEST_DB_PASSWORD", "");
        try (var connection = DriverManager.getConnection("jdbc:mariadb://127.0.0.1:" + port + "/?sslMode=disable", user, password); var statement = connection.createStatement()) {
            statement.executeUpdate("DROP DATABASE IF EXISTS bridges_test");
            statement.executeUpdate("CREATE DATABASE bridges_test");
        }
        return new StorageSettings(StorageSettings.Type.MARIADB, Path.of("unused"), "127.0.0.1", port, "bridges_test", user, password, 6, "disable", 1000);
    }
}
