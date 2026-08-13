package io.loyloy.nicky.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import io.loyloy.nicky.text.AmpersandColors;

/**
 * Nickname persistence.
 *
 * <p>Replaces the old {@code databases.SQL}/{@code MySQL}/{@code SQLite} trio.
 * That code held a single {@link Connection} in a field, reconnected from a
 * "keep alive" timer when it noticed the connection had died, and reached the
 * database from whichever thread happened to call it. This is a HikariCP pool,
 * so a dropped connection is replaced transparently and concurrent callers no
 * longer serialise behind one socket.
 *
 * <p>Every method here blocks on the database. Callers must stay off the main
 * thread; {@code Nicky} routes commands and joins through the async scheduler.
 */
public final class NicknameStore implements AutoCloseable {

    /** The widest nickname the {@code nick} column will hold, colour codes included. */
    public static final int NICKNAME_COLUMN_MAX = 64;

    private final Logger logger;
    private final HikariDataSource dataSource;
    private final String table;

    /**
     * Nickname by UUID string. Empty means "looked up, has no nickname" -- the
     * old code stored a null for this and used a plain {@link java.util.HashMap}
     * that async command threads and the main thread both wrote to.
     */
    private final Map<String, Optional<String>> cache = new ConcurrentHashMap<>();

    private NicknameStore(Logger logger, HikariDataSource dataSource, String table) {
        this.logger = logger;
        this.dataSource = dataSource;
        this.table = table;
    }

    /**
     * Opens the PlanetScale Postgres backend.
     *
     * @param logger    the plugin logger
     * @param host      hostname
     * @param port      port
     * @param database  database name
     * @param user      role name
     * @param password  role password
     * @param sslMode   libpq ssl mode, normally {@code verify-full}
     * @param poolSize  maximum pooled connections
     * @param table     table name
     * @return the open store
     */
    public static NicknameStore postgres(Logger logger, String host, int port, String database,
                                         String user, String password, String sslMode,
                                         int poolSize, String table) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("nicky-postgres");
        config.setJdbcUrl("jdbc:postgresql://" + host + ":" + port + "/" + database);
        config.setDriverClassName(org.postgresql.Driver.class.getName());
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(Math.max(1, poolSize));
        config.setMinimumIdle(1);
        config.setConnectionTimeout(5_000L);
        config.setMaxLifetime(1_800_000L);
        config.addDataSourceProperty("sslmode", sslMode);
        // pgjdbc cannot read the OS trust store the way libpq's
        // "sslrootcert=system" does, so point it at the JVM's instead. Shadow
        // rewrites this to the relocated class name at build time, which is why
        // it is derived from the class rather than written out as a string --
        // config.yml never has to mention it.
        config.addDataSourceProperty("sslfactory", org.postgresql.ssl.DefaultJavaSSLFactory.class.getName());
        config.addDataSourceProperty("ApplicationName", "Nicky");

        return new NicknameStore(logger, new HikariDataSource(config), table);
    }

    /**
     * Opens the local SQLite backend, for servers with no shared database.
     *
     * @param logger the plugin logger
     * @param file   the database file
     * @return the open store
     */
    public static NicknameStore sqlite(Logger logger, java.io.File file) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("nicky-sqlite");
        config.setJdbcUrl("jdbc:sqlite:" + file.getAbsolutePath());
        // Not shaded: SQLite is the standalone fallback, and the 14 MB driver is
        // not worth carrying for it. Paper bundles org.xerial:sqlite-jdbc.
        config.setDriverClassName("org.sqlite.JDBC");
        // SQLite takes a write lock over the whole file, so extra connections
        // buy contention rather than throughput.
        config.setMaximumPoolSize(1);
        config.setConnectionTimeout(5_000L);

        return new NicknameStore(logger, new HikariDataSource(config), "nicky");
    }

    /**
     * Creates the table if this is a fresh install.
     *
     * @throws SQLException if the database is unreachable or refuses the DDL
     */
    public void createTable() throws SQLException {
        // Valid on both Postgres and SQLite.
        String ddl = """
                CREATE TABLE IF NOT EXISTS %s (
                  uuid       VARCHAR(36) NOT NULL PRIMARY KEY,
                  nick       VARCHAR(%d) NOT NULL,
                  nick_plain VARCHAR(%d) NOT NULL,
                  name       VARCHAR(32) NOT NULL
                )""".formatted(table, NICKNAME_COLUMN_MAX, NICKNAME_COLUMN_MAX);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(ddl)) {
            statement.execute();
        }
    }

    /**
     * Looks up a player's raw nickname, colour codes and all.
     *
     * @param uuid the player UUID, in canonical dashed form
     * @return the nickname, or null if they have none
     */
    public String downloadNick(String uuid) {
        Optional<String> cached = cache.get(uuid);
        if (cached != null) {
            return cached.orElse(null);
        }

        String nick = queryOne("SELECT nick FROM " + table + " WHERE uuid = ?",
                statement -> statement.setString(1, uuid),
                row -> row.getString("nick"));

        cache.put(uuid, Optional.ofNullable(nick));
        return nick;
    }

    /**
     * Finds the owner of a nickname, ignoring colour codes.
     *
     * @param nick the nickname
     * @return the owner's UUID, or null if nobody holds it
     */
    public UUID getOwner(String nick) {
        String plain = AmpersandColors.strip(nick);
        String uuid = queryOne("SELECT uuid FROM " + table + " WHERE nick_plain = ?",
                statement -> statement.setString(1, plain),
                row -> row.getString("uuid"));

        if (uuid == null) {
            return null;
        }
        try {
            return UUID.fromString(uuid);
        } catch (IllegalArgumentException e) {
            logger.warning("Row for nickname '" + plain + "' has a malformed uuid: " + uuid);
            return null;
        }
    }

    /**
     * Searches nicknames by substring, case-insensitively.
     *
     * <p>The old implementation matched against the {@code nick} column, which
     * still holds the colour codes -- so searching for {@code Steve} missed
     * {@code &aSte&bve}. This matches {@code nick_plain} instead, which is what
     * players actually see.
     *
     * @param search the substring to look for
     * @return every match, newest first is not guaranteed
     */
    public List<SearchedPlayer> searchNicks(String search) {
        String pattern = "%" + escapeLike(search.toLowerCase(Locale.ROOT)) + "%";
        List<SearchedPlayer> results = new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT uuid, nick, name FROM " + table
                             + " WHERE LOWER(nick_plain) LIKE ? ESCAPE '\\'")) {
            statement.setString(1, pattern);
            try (ResultSet set = statement.executeQuery()) {
                while (set.next()) {
                    results.add(new SearchedPlayer(
                            set.getString("uuid"), set.getString("nick"), set.getString("name")));
                }
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Nickname search for '" + search + "' failed", e);
        }

        return results;
    }

    /**
     * Stores a nickname, replacing any the player already had.
     *
     * @param uuid the player UUID
     * @param nick the nickname with colour codes
     * @param name the player's current username
     */
    public void uploadNick(String uuid, String nick, String name) {
        // The old code deleted then inserted from two separate calls, which lost
        // the nickname outright if the process died between them.
        boolean stored = execute("""
                INSERT INTO %s (uuid, nick, nick_plain, name) VALUES (?, ?, ?, ?)
                ON CONFLICT (uuid) DO UPDATE
                SET nick = EXCLUDED.nick, nick_plain = EXCLUDED.nick_plain, name = EXCLUDED.name
                """.formatted(table),
                statement -> {
                    statement.setString(1, uuid);
                    statement.setString(2, nick);
                    statement.setString(3, AmpersandColors.strip(nick));
                    statement.setString(4, name);
                });

        if (stored) {
            cache.put(uuid, Optional.of(nick));
        }
    }

    /**
     * Removes a player's nickname.
     *
     * @param uuid the player UUID
     */
    public void deleteNick(String uuid) {
        if (execute("DELETE FROM " + table + " WHERE uuid = ?",
                statement -> statement.setString(1, uuid))) {
            cache.put(uuid, Optional.empty());
        }
    }

    /**
     * Records the player's current username against their stored nickname, so
     * {@code /realname} can report who owns it after a name change.
     *
     * @param uuid the player UUID
     * @param name the current username
     */
    public void updatePlayerName(String uuid, String name) {
        execute("UPDATE " + table + " SET name = ? WHERE uuid = ?",
                statement -> {
                    statement.setString(1, name);
                    statement.setString(2, uuid);
                });
    }

    /**
     * Drops a player from the lookup cache, forcing the next read to hit the
     * database. Used on quit and on config reload.
     *
     * @param uuid the player UUID
     */
    public void removeFromCache(String uuid) {
        cache.remove(uuid);
    }

    /** Empties the lookup cache. */
    public void clearCache() {
        cache.clear();
    }

    @Override
    public void close() {
        cache.clear();
        dataSource.close();
    }

    // -- internals ---------------------------------------------------------

    private interface Binder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private interface RowReader<T> {
        T read(ResultSet set) throws SQLException;
    }

    private <T> T queryOne(String sql, Binder binder, RowReader<T> reader) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet set = statement.executeQuery()) {
                return set.next() ? reader.read(set) : null;
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Query failed: " + sql, e);
            return null;
        }
    }

    private boolean execute(String sql, Binder binder) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Statement failed: " + sql, e);
            return false;
        }
    }

    private static String escapeLike(String input) {
        return input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** One row from a {@code /realname} search. */
    public record SearchedPlayer(String uuid, String nick, String name) {
    }
}
