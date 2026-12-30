package com.mineplexbridges.storage;

import java.nio.file.Path;

/** Connection settings. The password never appears in {@link #toString()}. */
public record StorageSettings(Type type, Path sqliteFile, String host, int port, String database, String username, String password,
                              int poolSize, String sslMode, int queueLimit) {

    public enum Type { SQLITE, MYSQL, MARIADB }

    @Override
    public String toString() {
        return type == Type.SQLITE ? "SQLite (" + sqliteFile.getFileName() + ")" : type + " (" + username + "@" + host + ":" + port + "/" + database + ")";
    }
}
