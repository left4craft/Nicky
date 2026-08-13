package io.loyloy.nicky.command;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.loyloy.nicky.NicknameManager;
import io.loyloy.nicky.Nicky;
import io.loyloy.nicky.NickyMessages;
import io.loyloy.nicky.storage.NicknameStore;
import io.loyloy.nicky.text.AmpersandColors;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

/**
 * {@code /realname <search>} -- who is hiding behind a nickname.
 */
public final class RealNameCommand extends AsyncCommand {

    private static final int DEFAULT_MIN_SEARCH_LENGTH = 1;

    public RealNameCommand(Nicky plugin) {
        super(plugin);
    }

    @Override
    protected void run(CommandSender sender, String[] args) {
        NickyMessages messages = messages();
        NicknameManager nicknames = nicknames();

        if (!sender.hasPermission("nicky.realname")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_REALNAME_PERMISSION));
            return;
        }
        if (args.length != 1) {
            sender.sendMessage(messages.bare(messages.HELP_COMMAND_REALNAME));
            return;
        }

        String search = args[0];
        int minSearchLength = Math.max(DEFAULT_MIN_SEARCH_LENGTH, nicknames.settings().minLength());
        if (search.length() < minSearchLength) {
            sender.sendMessage(messages.prefixed(messages.ERROR_SEARCH_TOO_SHORT,
                    "min", String.valueOf(nicknames.settings().minLength()),
                    "max", String.valueOf(nicknames.settings().maxLength())));
            return;
        }

        List<NicknameStore.SearchedPlayer> results = nicknames.search(search);
        if (results.isEmpty()) {
            sender.sendMessage(messages.prefixed(messages.REALNAME_NOBODY, "query", search));
            return;
        }

        sender.sendMessage(messages.prefixed(messages.REALNAME_FOUND, "query", search));

        // Online players first, as before.
        List<NicknameStore.SearchedPlayer> ordered = new ArrayList<>(results);
        ordered.sort(Comparator.comparing(result -> !isOnline(result)));

        for (NicknameStore.SearchedPlayer result : ordered) {
            sender.sendMessage(messages.prefixed(messages.REALNAME_FOUND_ENTRY,
                    "nickname", AmpersandColors.strip(nicknames.formatForServer(result.nick())),
                    "username", username(result)));
        }
    }

    private boolean isOnline(NicknameStore.SearchedPlayer result) {
        OfflinePlayer player = offlinePlayer(result);
        return player != null && player.isOnline();
    }

    private String username(NicknameStore.SearchedPlayer result) {
        OfflinePlayer player = offlinePlayer(result);
        String current = player == null ? null : player.getName();
        return current != null ? current : result.name();
    }

    private OfflinePlayer offlinePlayer(NicknameStore.SearchedPlayer result) {
        try {
            return plugin.getServer().getOfflinePlayer(java.util.UUID.fromString(result.uuid()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
