package io.loyloy.nicky.command;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import io.loyloy.nicky.NicknameManager;
import io.loyloy.nicky.Nicky;
import io.loyloy.nicky.NickyMessages;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /delnick} and {@code /delnick <player>}.
 */
public final class DelNickCommand extends AsyncCommand {

    public DelNickCommand(Nicky plugin) {
        super(plugin);
    }

    @Override
    protected void run(CommandSender sender, String[] args) {
        boolean admin = !(sender instanceof Player)
                || (sender.hasPermission("nicky.del.other") && args.length > 0);
        if (admin) {
            runAsAdmin(sender, args);
        } else {
            runAsPlayer((Player) sender, args);
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length <= 1 && source.getSender().hasPermission("nicky.del.other")) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return plugin.getServer().getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .toList();
        }
        return List.of();
    }

    private void runAsAdmin(CommandSender sender, String[] args) {
        NickyMessages messages = messages();

        if (!sender.hasPermission("nicky.del.other") && !sender.hasPermission("nicky.set.other")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_DELETE_OTHER_PERMISSION,
                    "receiver", args.length > 0 ? args[0] : ""));
            return;
        }
        if (args.length != 1) {
            sender.sendMessage(messages.bare(messages.COMMAND_DELNICK_USAGE_ADMIN));
            return;
        }

        OfflinePlayer target = plugin.getServer().getOfflinePlayer(args[0]);
        boolean known = target.hasPlayedBefore()
                || target.isOnline()
                || nicknames().loadNickname(target.getUniqueId()).isPresent();
        if (!known) {
            sender.sendMessage(messages.prefixed(messages.ERROR_PLAYER_NOT_FOUND, "player", args[0]));
            return;
        }

        delNickname(sender, target);
    }

    private void runAsPlayer(Player sender, String[] args) {
        NickyMessages messages = messages();

        if (!sender.hasPermission("nicky.del")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_DELETE_OWN_PERMISSION,
                    "receiver", sender.getName()));
            return;
        }
        if (args.length != 0) {
            sender.sendMessage(messages.bare(messages.COMMAND_DELNICK_USAGE_PLAYER));
            return;
        }

        delNickname(sender, sender);
    }

    /**
     * Clears a nickname and tells everyone involved. Blocks; call from an async
     * thread. Shared with {@code /nick <player> <their own name>}.
     *
     * @param sender who asked
     * @param target whose nickname goes away
     */
    void delNickname(CommandSender sender, OfflinePlayer target) {
        NickyMessages messages = messages();
        NicknameManager nicknames = nicknames();

        String oldNick = nicknames.rawNickname(target.getUniqueId())
                .or(() -> nicknames.loadNickname(target.getUniqueId()))
                .map(nicknames::formatForServer)
                .orElseGet(() -> String.valueOf(target.getName()));

        nicknames.remove(target);

        Player online = target.getPlayer();
        if (online != null) {
            sync(() -> nicknames.applyDisplay(online));
        }

        if (sender.equals(target)) {
            sender.sendMessage(messages.prefixed(messages.NICKNAME_DELETED_OWN,
                    "username", sender.getName(), "nickname", oldNick));
            return;
        }

        String senderNickname = sender instanceof Player player
                ? nicknames.rawNickname(player.getUniqueId())
                        .map(nicknames::formatForServer)
                        .orElse(sender.getName())
                : sender.getName();

        if (online != null) {
            online.sendMessage(messages.prefixed(messages.NICKNAME_WAS_DELETED,
                    "nickname", oldNick,
                    "admin", sender.getName(),
                    "admin_nickname", senderNickname));
        }
        sender.sendMessage(messages.prefixed(messages.NICKNAME_DELETED_OTHER,
                "receiver", String.valueOf(target.getName()),
                "receiver_nickname", oldNick));
    }
}
