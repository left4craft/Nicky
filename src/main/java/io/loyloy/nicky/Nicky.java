package io.loyloy.nicky;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

import io.loyloy.nicky.api.NicknameService;
import io.loyloy.nicky.command.DelNickCommand;
import io.loyloy.nicky.command.NickCommand;
import io.loyloy.nicky.command.NickyCommand;
import io.loyloy.nicky.command.RealNameCommand;
import io.loyloy.nicky.papi.NickyExpansion;
import io.loyloy.nicky.storage.NicknameStore;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Nickname plugin for the Left4Craft network.
 *
 * <p>This is the Paper 26.2 rewrite of Melonking's Nicky 0.9. The plugin class
 * used to be a bag of mutable statics -- database handle, every config value,
 * the online nickname map -- that {@code reloadNickyConfig()} rewrote in place.
 * State now lives in {@link NicknameManager} and {@link NickySettings}, and a
 * reload swaps whole objects rather than editing them under running threads.
 *
 * <p>Nicky no longer depends on Vault. Permission checks go through
 * {@link org.bukkit.permissions.Permissible#hasPermission}, which LuckPerms
 * answers directly.
 */
public final class Nicky extends JavaPlugin {

    private NickySettings settings;
    private NickyMessages messages;
    private NicknameStore store;
    private NicknameManager nicknames;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("messages.yml", false);

        try {
            start();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Nicky could not start", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);
        registerCommands();

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new NickyExpansion(this).register();
        }

        getServer().getServicesManager()
                .register(NicknameService.class, nicknames, this, ServicePriority.Normal);

        // Anyone already online -- a /reload, or the plugin being enabled late.
        loadOnlinePlayers();
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (store != null) {
            store.close();
        }
    }

    /**
     * Re-reads config and messages and rebuilds the connection pool.
     *
     * @throws SQLException if the new settings cannot reach the database
     * @throws IOException  if messages.yml cannot be read
     */
    public void reloadNicky() throws SQLException, IOException {
        reloadConfig();
        NicknameStore previous = store;
        try {
            start();
        } finally {
            if (previous != null && previous != store) {
                previous.close();
            }
        }
        loadOnlinePlayers();
    }

    private void start() throws SQLException, IOException {
        settings = NickySettings.from(getConfig());
        messages = loadMessages();
        store = openStore(settings);
        store.createTable();
        nicknames = new NicknameManager(this, store, settings);

        getLogger().info("Storage: " + settings.storage()
                + (settings.storage() == NickySettings.Storage.POSTGRESQL
                        ? " (" + settings.host() + ":" + settings.port() + "/" + settings.database() + ")"
                        : ""));
    }

    private NicknameStore openStore(NickySettings config) {
        return switch (config.storage()) {
            case POSTGRESQL -> NicknameStore.postgres(getLogger(), config.host(), config.port(),
                    config.database(), config.user(), config.password(), config.sslMode(),
                    config.poolSize(), config.table());
            case SQLITE -> NicknameStore.sqlite(getLogger(), new File(getDataFolder(), "nicknames.db"));
        };
    }

    private NickyMessages loadMessages() throws IOException {
        YamlConfiguration defaults = new YamlConfiguration();
        YamlConfiguration file = new YamlConfiguration();

        try (Reader bundled = new InputStreamReader(
                Objects.requireNonNull(getResource("messages.yml"), "bundled messages.yml missing"),
                java.nio.charset.StandardCharsets.UTF_8)) {
            defaults.load(bundled);
        } catch (Exception e) {
            throw new IOException("could not read the bundled messages.yml", e);
        }

        try {
            file.load(new File(getDataFolder(), "messages.yml"));
        } catch (Exception e) {
            getLogger().log(Level.WARNING,
                    "messages.yml could not be read; falling back to the bundled defaults", e);
        }
        file.setDefaults(defaults);

        return new NickyMessages(file, getConfig());
    }

    private void registerCommands() {
        DelNickCommand delNick = new DelNickCommand(this);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var commands = event.registrar();
            commands.register("nick", "Set a nickname", List.of(), new NickCommand(this, delNick));
            commands.register("delnick", "Unset a nickname", List.of(), delNick);
            commands.register("realname", "See the owner of a nickname", List.of("rn"),
                    new RealNameCommand(this));
            commands.register("nicky", "Nicky help and reload", List.of(), new NickyCommand(this));
        });
    }

    private void loadOnlinePlayers() {
        List<Player> players = List.copyOf(getServer().getOnlinePlayers());
        if (players.isEmpty()) {
            return;
        }

        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            for (Player player : players) {
                nicknames.load(player);
            }
            getServer().getScheduler().runTask(this, () -> {
                for (Player player : players) {
                    if (player.isOnline()) {
                        nicknames.applyDisplay(player);
                    }
                }
            });
        });
    }

    /**
     * The live nickname manager, also registered as {@link NicknameService}.
     *
     * @return the manager
     */
    public NicknameManager nicknames() {
        return nicknames;
    }

    /**
     * The current settings snapshot.
     *
     * @return the settings
     */
    public NickySettings settings() {
        return settings;
    }

    /**
     * The loaded messages.
     *
     * @return the messages
     */
    public NickyMessages messages() {
        return messages;
    }
}
