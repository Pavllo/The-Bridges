package com.mineplexbridges.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns connections and the worker threads. SQLite uses a single writer connection in WAL mode; MySQL and MariaDB use
 * a HikariCP pool. All work runs off the calling thread through a bounded queue.
 */
public final class DatabaseManager implements AutoCloseable {

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final StorageSettings settings;
    private final Logger logger;
    private final ThreadPoolExecutor workers;
    private final AtomicLong operations = new AtomicLong();
    private final AtomicLong totalNanos = new AtomicLong();
    private final AtomicLong worstNanos = new AtomicLong();
    private HikariDataSource pool;
    private Connection sqlite;

    public DatabaseManager(StorageSettings settings, Logger logger) {
        this.settings = settings;
        this.logger = logger;
        int threads = settings.type() == StorageSettings.Type.SQLITE ? 1 : Math.max(1, Math.min(settings.poolSize(), 16));
        this.workers = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(settings.queueLimit()), runnable -> {
            Thread thread = new Thread(runnable, "bridges-database");
            thread.setDaemon(true);
            return thread;
        });
    }

    public boolean isSqlite() {
        return settings.type() == StorageSettings.Type.SQLITE;
    }

    /** Connects and migrates. Called once during startup, before any player can join. */
    public void open() throws SQLException {
        if (isSqlite()) {
            openSqlite();
        } else {
            HikariConfig config = new HikariConfig();
            config.setPoolName("bridges");
            config.setDriverClassName(org.mariadb.jdbc.Driver.class.getName());
            config.setJdbcUrl("jdbc:mariadb://" + settings.host() + ":" + settings.port() + "/" + settings.database()
                    + "?sslMode=" + settings.sslMode());
            config.setUsername(settings.username());
            config.setPassword(settings.password());
            config.setMaximumPoolSize(settings.poolSize());
            config.setMinimumIdle(Math.min(2, settings.poolSize()));
            config.setConnectionTimeout(10_000);
            config.setMaxLifetime(TimeUnit.MINUTES.toMillis(25));
            config.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
            try {
                pool = new HikariDataSource(config);
            } catch (RuntimeException e) {
                throw new SQLException("Cannot connect to " + settings + ": " + e.getMessage(), e);
            }
        }
        withConnection(connection -> new MigrationManager(isSqlite() ? "sqlite" : "mysql", logger).migrate(connection));
        logger.info("Storage ready: " + settings);
    }

    private void openSqlite() throws SQLException {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("The server does not ship an SQLite driver", e);
        }
        sqlite = DriverManager.getConnection("jdbc:sqlite:" + settings.sqliteFile().toAbsolutePath());
        try (Statement statement = sqlite.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("PRAGMA busy_timeout=5000");
        }
    }

    private <T> T withConnection(Work<T> work) throws SQLException {
        if (!isSqlite()) {
            try (Connection connection = pool.getConnection()) {
                return work.run(connection);
            }
        }
        if (sqlite == null || sqlite.isClosed()) {
            logger.warning("SQLite connection was closed, reopening");
            openSqlite();
        }
        return work.run(sqlite);
    }

    /** Runs on a worker thread. The future fails, rather than blocks, when the queue is full. */
    public <T> CompletableFuture<T> submit(Work<T> work) {
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            workers.execute(() -> {
                long started = System.nanoTime();
                try {
                    future.complete(withConnection(work));
                } catch (Throwable e) {
                    logger.log(Level.SEVERE, "Database operation failed", e);
                    future.completeExceptionally(e);
                } finally {
                    long nanos = System.nanoTime() - started;
                    operations.incrementAndGet();
                    totalNanos.addAndGet(nanos);
                    worstNanos.accumulateAndGet(nanos, Math::max);
                }
            });
        } catch (RejectedExecutionException e) {
            logger.severe("Database queue is full or closed; an operation was rejected");
            future.completeExceptionally(e);
        }
        return future;
    }

    /** Like {@link #submit}, inside one transaction that is retried once if the database reports a deadlock. */
    public <T> CompletableFuture<T> transaction(Work<T> work) {
        return submit(connection -> {
            for (int attempt = 0; ; attempt++) {
                connection.setAutoCommit(false);
                try {
                    T result = work.run(connection);
                    connection.commit();
                    return result;
                } catch (SQLException e) {
                    connection.rollback();
                    boolean deadlock = "40001".equals(e.getSQLState());
                    if (!deadlock || attempt >= 4) {
                        throw e;
                    }
                } catch (RuntimeException e) {
                    connection.rollback();
                    throw e;
                } finally {
                    connection.setAutoCommit(true);
                }
            }
        });
    }

    public record Metrics(long operations, double averageMillis, double worstMillis, int queued) { }

    public Metrics metrics() {
        long count = operations.get();
        return new Metrics(count, count == 0 ? 0 : totalNanos.get() / 1e6 / count, worstNanos.get() / 1e6, workers.getQueue().size());
    }

    /** Finishes queued work, waiting at most the given time. */
    public boolean close(long timeoutMillis) {
        workers.shutdown();
        boolean finished = false;
        try {
            finished = workers.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS);
            if (!finished) {
                logger.severe("Database did not finish in time; " + workers.shutdownNow().size() + " operations were dropped");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (sqlite != null) {
                sqlite.close();
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Could not close SQLite", e);
        }
        if (pool != null) {
            pool.close();
        }
        return finished;
    }

    @Override
    public void close() {
        close(10_000);
    }
}
