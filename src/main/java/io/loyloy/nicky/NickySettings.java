package io.loyloy.nicky;

import java.util.List;
import java.util.Locale;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * An immutable snapshot of {@code config.yml}.
 *
 * <p>The old plugin scattered these across a dozen mutable statics that
 * {@code reloadNickyConfig()} rewrote in place, so a command running on an async
 * thread could observe a half-applied reload. Reading them once into a record
 * and swapping the reference means a reload is atomic from every reader's point
 * of view.
 *
 * @param storage       backend to use
 * @param host          database host
 * @param port          database port
 * @param database      database name
 * @param user          database role
 * @param password      database password
 * @param sslMode       libpq ssl mode for Postgres
 * @param poolSize      maximum pooled connections
 * @param table         nickname table name
 * @param updateTabList whether to rewrite the player list entry with the nickname
 * @param unique        whether two players may hold the same nickname
 * @param nickPrefix    markup prepended to every nickname
 * @param maxLength     longest allowed nickname, colour codes excluded
 * @param minLength     shortest allowed nickname, colour codes excluded
 * @param characters    regex matching characters that are <em>not</em> allowed
 * @param blacklist     substrings no nickname may contain
 * @param colorLimit    whether {@code nicky.limit.color.n} caps distinct colours
 * @param joinLeave     whether Nicky replaces the join and quit messages
 * @param displayName   whether Nicky sets the player's display name
 */
public record NickySettings(
        Storage storage,
        String host,
        int port,
        String database,
        String user,
        String password,
        String sslMode,
        int poolSize,
        String table,
        boolean updateTabList,
        boolean unique,
        String nickPrefix,
        int maxLength,
        int minLength,
        String characters,
        List<String> blacklist,
        boolean colorLimit,
        boolean joinLeave,
        boolean displayName) {

    /** Supported storage backends. */
    public enum Storage {
        /** PlanetScale Postgres, shared with LuckPerms and LiteBans. */
        POSTGRESQL,
        /** A local file, for a server with no shared database. */
        SQLITE
    }

    /**
     * Reads the settings out of a loaded config.
     *
     * @param config the plugin config
     * @return the snapshot
     * @throws IllegalArgumentException if {@code type} names an unsupported backend
     */
    public static NickySettings from(FileConfiguration config) {
        String type = config.getString("type", "postgresql").toLowerCase(Locale.ROOT);
        Storage storage = switch (type) {
            case "postgresql", "postgres", "psql" -> Storage.POSTGRESQL;
            case "sqlite" -> Storage.SQLITE;
            case "mysql", "mariadb" -> throw new IllegalArgumentException(
                    "storage type '" + type + "' is no longer supported -- the network moved to "
                            + "PostgreSQL. Set type: postgresql and fill in the connection details.");
            default -> throw new IllegalArgumentException("unknown storage type: " + type);
        };

        return new NickySettings(
                storage,
                config.getString("host", "localhost"),
                config.getInt("port", 5432),
                config.getString("database", "postgres"),
                config.getString("user", "postgres"),
                config.getString("password", ""),
                config.getString("ssl_mode", "verify-full"),
                config.getInt("pool_size", 2),
                config.getString("table_name", "nicky"),
                config.getBoolean("tab", false),
                config.getBoolean("unique", true),
                config.getString("prefix", ""),
                config.getInt("length", 20),
                config.getInt("min_length", 3),
                config.getString("characters", "[^a-zA-Z0-9_&!#]"),
                config.getStringList("blacklist"),
                config.getBoolean("enable_color_limit", false),
                config.getBoolean("enable_join_leave", false),
                config.getBoolean("set_display_name", true));
    }
}
