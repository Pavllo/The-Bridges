package com.mineplexbridges.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SqliteStorageTest extends StorageContract {

    @TempDir
    Path folder;

    @Override
    StorageSettings settings() {
        return new StorageSettings(StorageSettings.Type.SQLITE, folder.resolve("bridges.db"), "", 0, "", "", "", 1, "disable", 1000);
    }

    @Test
    void settingsNeverPrintThePassword() {
        StorageSettings settings = new StorageSettings(StorageSettings.Type.MYSQL, folder, "db", 3306, "b", "u", "s3cret", 5, "disable", 10);
        assertFalse(settings.toString().contains("s3cret"));
    }

    @Test
    void newerSchemaIsRefused() throws Exception {
        database.submit(c -> c.createStatement().executeUpdate("INSERT INTO schema_version VALUES (99, 'future', 0)")).join();
        database.close(5000);
        DatabaseManager second = new DatabaseManager(settings(), LOG);
        assertThrows(java.sql.SQLException.class, second::open);
        second.close(1000);
        database = null;
    }
}
