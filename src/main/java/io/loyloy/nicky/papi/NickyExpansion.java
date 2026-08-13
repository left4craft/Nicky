package io.loyloy.nicky.papi;

import io.loyloy.nicky.Nicky;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Exposes nicknames to PlaceholderAPI.
 *
 * <ul>
 *   <li>{@code %nicky_nickname%} -- the nickname with its colours, or the
 *       username if they have none.</li>
 *   <li>{@code %nicky_nickname_plain%} -- the same, formatting stripped.</li>
 *   <li>{@code %nicky_has_nickname%} -- {@code true} or {@code false}.</li>
 * </ul>
 *
 * <p>All three answer from cache, so they cost nothing to put in a scoreboard
 * that refreshes every tick. The old expansion called
 * {@code Nicky.getNickname(uuid)}, which threw a
 * {@link NullPointerException} for anyone offline.
 */
public final class NickyExpansion extends PlaceholderExpansion {

    private final Nicky plugin;

    public NickyExpansion(Nicky plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getPluginMeta().getAuthors());
    }

    @Override
    public @NotNull String getIdentifier() {
        return "nicky";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String identifier) {
        if (player == null) {
            return null;
        }

        return switch (identifier) {
            case "nickname" -> plugin.nicknames()
                    .rawNickname(player.getUniqueId())
                    .map(plugin.nicknames()::formatForServer)
                    .orElseGet(player::getName);
            case "nickname_plain" -> plugin.nicknames()
                    .plainNickname(player.getUniqueId())
                    .orElseGet(player::getName);
            case "has_nickname" -> String.valueOf(
                    plugin.nicknames().rawNickname(player.getUniqueId()).isPresent());
            default -> null;
        };
    }
}
