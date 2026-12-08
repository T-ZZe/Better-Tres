package fr.nightguard.storage;

import fr.nightguard.violations.Severity;
import fr.nightguard.violations.ViolationRecord;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stockage SQLite. Une seule connexion, utilisée exclusivement par un thread dédié : aucune E/S
 * disque sur le thread principal. Le driver est fourni par le serveur Paper.
 */
public final class SqliteStorage implements Storage {

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "NightGuard-Storage");
        t.setDaemon(true);
        return t;
    });
    private final Logger logger;
    private final int maxHistoryPerPlayer;
    private Connection connection; // accès uniquement depuis l'executor

    public SqliteStorage(File databaseFile, int maxHistoryPerPlayer, Logger logger) {
        this.logger = logger;
        this.maxHistoryPerPlayer = maxHistoryPerPlayer;
        File parent = databaseFile.getAbsoluteFile().getParentFile();
        if (parent != null) {
            //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        }
        try {
            run(() -> {
                connect(databaseFile);
                return null;
            }).join();
        } catch (RuntimeException e) {
            executor.shutdownNow();
            throw e;
        }
    }

    private void connect(File file) {
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS violations (
                          id INTEGER PRIMARY KEY AUTOINCREMENT,
                          ts INTEGER NOT NULL,
                          uuid TEXT NOT NULL,
                          player TEXT NOT NULL,
                          check_name TEXT NOT NULL,
                          reason TEXT,
                          weight REAL,
                          vl REAL,
                          severity TEXT,
                          action TEXT,
                          ping INTEGER
                        )""");
                st.execute("CREATE INDEX IF NOT EXISTS idx_violations_uuid ON violations(uuid, id)");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS events (
                          id INTEGER PRIMARY KEY AUTOINCREMENT,
                          ts INTEGER NOT NULL,
                          uuid TEXT,
                          player TEXT,
                          type TEXT NOT NULL,
                          details TEXT
                        )""");
            }
        } catch (ClassNotFoundException | SQLException e) {
            throw new IllegalStateException("Impossible d'ouvrir la base SQLite : " + e.getMessage(), e);
        }
    }

    private <T> CompletableFuture<T> run(Supplier<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                try {
                    future.complete(task.get());
                } catch (Throwable t) {
                    future.completeExceptionally(t);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            future.completeExceptionally(e);
        }
        return future;
    }

    private <T> CompletableFuture<T> runLogged(Supplier<T> task) {
        return run(task).whenComplete((v, t) -> {
            if (t != null && !(t instanceof java.util.concurrent.RejectedExecutionException)) {
                logger.log(Level.WARNING, "Erreur de stockage NightGuard", t);
            }
        });
    }

    @Override
    public CompletableFuture<Void> logViolation(ViolationRecord r) {
        return runLogged(() -> {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO violations(ts, uuid, player, check_name, reason, weight, vl, severity, action, ping)
                    VALUES (?,?,?,?,?,?,?,?,?,?)""")) {
                ps.setLong(1, r.timestamp());
                ps.setString(2, r.uuid().toString());
                ps.setString(3, r.player());
                ps.setString(4, r.check());
                ps.setString(5, r.reason());
                ps.setDouble(6, r.weight());
                ps.setDouble(7, r.vl());
                ps.setString(8, r.severity().name());
                ps.setString(9, r.action());
                ps.setInt(10, r.ping());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
            prune(r.uuid());
            return null;
        });
    }

    private void prune(UUID uuid) {
        try (PreparedStatement ps = connection.prepareStatement("""
                DELETE FROM violations WHERE uuid = ? AND id NOT IN (
                  SELECT id FROM violations WHERE uuid = ? ORDER BY id DESC LIMIT ?)""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, uuid.toString());
            ps.setInt(3, maxHistoryPerPlayer);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public CompletableFuture<Void> logEvent(long timestamp, UUID uuid, String player, String type, String details) {
        return runLogged(() -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO events(ts, uuid, player, type, details) VALUES (?,?,?,?,?)")) {
                ps.setLong(1, timestamp);
                ps.setString(2, uuid == null ? null : uuid.toString());
                ps.setString(3, player);
                ps.setString(4, type);
                ps.setString(5, details);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
            return null;
        });
    }

    @Override
    public CompletableFuture<List<ViolationRecord>> history(UUID uuid, int limit) {
        return runLogged(() -> {
            List<ViolationRecord> out = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement("""
                    SELECT ts, uuid, player, check_name, reason, weight, vl, severity, action, ping
                    FROM violations WHERE uuid = ? ORDER BY id DESC LIMIT ?""")) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new ViolationRecord(
                                rs.getLong(1), UUID.fromString(rs.getString(2)), rs.getString(3),
                                rs.getString(4), rs.getString(5), rs.getDouble(6), rs.getDouble(7),
                                Severity.parse(rs.getString(8), Severity.LOW), rs.getString(9), rs.getInt(10)));
                    }
                }
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
            return out;
        });
    }

    @Override
    public CompletableFuture<Integer> clearHistory(UUID uuid) {
        return runLogged(() -> {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM violations WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                return ps.executeUpdate();
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Override
    public void close() {
        executor.execute(() -> {
            try {
                if (connection != null) {
                    connection.close();
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Fermeture SQLite", e);
            }
        });
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
