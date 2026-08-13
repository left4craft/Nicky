package io.loyloy.nicky;

import io.loyloy.nicky.text.AmpersandColors;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Loads a player's nickname on join and drops it on quit.
 *
 * <p>The old listener called {@code new Nick(player).load()} inline, so every
 * join blocked the main thread on a database round trip -- survivable against a
 * database on the LAN, considerably less so against PlanetScale. The lookup now
 * happens on the async scheduler and the display name is applied once it lands.
 */
public final class PlayerListener implements Listener {

    private final Nicky plugin;

    PlayerListener(Nicky plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        NicknameManager nicknames = plugin.nicknames();

        if (plugin.settings().joinLeave()) {
            event.joinMessage(null);
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            nicknames.load(player);
            nicknames.refreshUsername(player);

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                nicknames.applyDisplay(player);

                if (plugin.settings().joinLeave()) {
                    plugin.getServer().broadcast(joinLeaveMessage(
                            plugin.messages().PLAYER_JOIN, player));
                }
            });
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        NicknameManager nicknames = plugin.nicknames();

        if (plugin.settings().joinLeave()) {
            event.quitMessage(null);
            plugin.getServer().broadcast(joinLeaveMessage(plugin.messages().PLAYER_LEAVE, player));
        }

        nicknames.unload(player);
    }

    private Component joinLeaveMessage(String template, Player player) {
        String nickname = plugin.nicknames().rawNickname(player.getUniqueId())
                .map(plugin.nicknames()::formatForServer)
                .orElseGet(player::getName);
        return AmpersandColors.format(template.replace("{nickname}", nickname));
    }
}
