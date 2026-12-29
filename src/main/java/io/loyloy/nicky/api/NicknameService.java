package io.loyloy.nicky.api;

import java.util.Optional;
import java.util.UUID;

import net.kyori.adventure.text.Component;

/**
 * Nicky's public surface, registered with Bukkit's
 * {@link org.bukkit.plugin.ServicesManager} on enable.
 *
 * <p>Other plugins should reach Nicky through this rather than through the
 * {@code Nicky} plugin class. Left4Chat renders nicknames in cross-server chat,
 * private messages and {@code /list}, and the old code reached into
 * {@code Nicky.getNickDatabase().downloadNick(uuid)} -- a blocking query against
 * an internal type, called from the main thread during tab completion. This
 * interface exposes only cached reads, so callers cannot stall the server by
 * accident.
 *
 * <pre>{@code
 * var registration = Bukkit.getServicesManager().getRegistration(NicknameService.class);
 * if (registration != null) {
 *     Optional<Component> nick = registration.getProvider().nickname(uuid);
 * }
 * }</pre>
 */
public interface NicknameService {

    /**
     * Returns a player's nickname to show, ampersand codes included. Codes that
     * their rank no longer allows are left out. {@link #loadNickname} has them.
     *
     * <p>Answers from cache. A player who has never been looked up on this
     * server reads as empty rather than triggering a query, so this is safe on
     * the main thread.
     *
     * @param uuid the player
     * @return the nickname's markup, or empty if they have none cached
     */
    Optional<String> rawNickname(UUID uuid);

    /**
     * Returns a player's nickname rendered for display, including the configured
     * nickname prefix.
     *
     * @param uuid the player
     * @return the rendered nickname, or empty if they have none cached
     */
    Optional<Component> nickname(UUID uuid);

    /**
     * Returns a player's nickname with the formatting stripped -- what a search
     * or a Discord webhook name should use.
     *
     * @param uuid the player
     * @return the plain nickname, or empty if they have none cached
     */
    Optional<String> plainNickname(UUID uuid);

    /**
     * Loads a player's nickname exactly as stored, bypassing the cache.
     *
     * <p>Blocks on the database. Never call this from the main thread.
     *
     * @param uuid the player
     * @return the raw nickname, or empty if they have none
     */
    Optional<String> loadNickname(UUID uuid);
}
