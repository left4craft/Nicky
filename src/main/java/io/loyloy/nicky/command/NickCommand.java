package io.loyloy.nicky.command;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.loyloy.nicky.NicknameManager;
import io.loyloy.nicky.Nicky;
import io.loyloy.nicky.NickyMessages;
import io.loyloy.nicky.NickySettings;
import io.loyloy.nicky.storage.NicknameStore;
import io.loyloy.nicky.text.AmpersandColors;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /nick <nickname>} and {@code /nick <player> <nickname>}.
 */
public final class NickCommand extends AsyncCommand {

    private final DelNickCommand delNick;

    public NickCommand(Nicky plugin, DelNickCommand delNick) {
        super(plugin);
        this.delNick = delNick;
    }

    @Override
    protected void run(CommandSender sender, String[] args) {
        boolean admin = !(sender instanceof Player) || (sender.hasPermission("nicky.set.other") && args.length >= 2);
        if (admin) {
            runAsAdmin(sender, args);
        } else {
            runAsPlayer((Player) sender, args);
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        // Only the admin form takes a player name, and only in the first slot.
        if (args.length <= 1 && source.getSender().hasPermission("nicky.set.other")) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT);
            return plugin.getServer().getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(java.util.Locale.ROOT).startsWith(prefix))
                    .toList();
        }
        return List.of();
    }

    private void runAsAdmin(CommandSender sender, String[] args) {
        NickyMessages messages = messages();

        if (!sender.hasPermission("nicky.set.other")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_CHANGE_OTHER_PERMISSION,
                    "receiver", args.length > 0 ? args[0] : ""));
            return;
        }
        if (args.length != 2) {
            sender.sendMessage(messages.bare(messages.COMMAND_NICK_USAGE_ADMIN));
            return;
        }

        OfflinePlayer target = plugin.getServer().getOfflinePlayer(args[0]);
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            sender.sendMessage(messages.prefixed(messages.ERROR_PLAYER_NOT_FOUND, "player", args[0]));
            return;
        }

        setNickname(sender, target, args[1]);
    }

    private void runAsPlayer(Player sender, String[] args) {
        NickyMessages messages = messages();

        if (!sender.hasPermission("nicky.set")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_CHANGE_OWN_PERMISSION));
            return;
        }
        if (args.length != 1) {
            sender.sendMessage(messages.bare(messages.COMMAND_NICK_USAGE_PLAYER));
            return;
        }

        setNickname(sender, sender, args[0]);
    }

    private void setNickname(CommandSender sender, OfflinePlayer target, String nickname) {
        NickyMessages messages = messages();
        NicknameManager nicknames = nicknames();

        // Setting your nickname to your own name is how you clear it.
        if (nickname.equals(target.getName())) {
            delNick.delNickname(sender, target);
            return;
        }

        String problem = problemWith(nickname, sender);
        if (problem != null) {
            sender.sendMessage(messages.prefixed(problem));
            return;
        }

        String plain = AmpersandColors.strip(nickname);

        if (nicknames.isBlacklisted(nickname) && !sender.hasPermission("nicky.noblacklist")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_NICKNAME_BLACKLISTED, "nickname", plain));
            return;
        }

        Optional<UUID> owner = nicknames.owner(nickname);
        if (owner.isPresent() && !owner.get().equals(target.getUniqueId())) {
            sender.sendMessage(messages.prefixed(messages.ERROR_NICKNAME_TAKEN, "nickname", plain));
            return;
        }

        nicknames.set(target, nickname);

        Player online = target.getPlayer();
        if (online != null) {
            sync(() -> nicknames.applyDisplay(online));
        }

        String display = nicknames.rawNickname(target.getUniqueId())
                .map(nicknames::formatForServer)
                .orElse(plain);

        if (sender.equals(target)) {
            sender.sendMessage(messages.prefixed(messages.NICKNAME_CHANGED_OWN,
                    "username", sender.getName(), "nickname", display));
            return;
        }

        String senderNickname = senderNickname(sender);
        if (online != null) {
            online.sendMessage(messages.prefixed(messages.NICKNAME_WAS_CHANGED,
                    "nickname", display,
                    "admin", sender.getName(),
                    "admin_nickname", senderNickname));
        }
        sender.sendMessage(messages.prefixed(messages.NICKNAME_CHANGED_OTHER,
                "receiver", String.valueOf(target.getName()),
                "receiver_nickname", display));
    }

    private String senderNickname(CommandSender sender) {
        if (sender instanceof Player player) {
            return nicknames().rawNickname(player.getUniqueId())
                    .map(nicknames()::formatForServer)
                    .orElse(sender.getName());
        }
        return sender.getName();
    }

    /**
     * Returns the message key describing what is wrong with a nickname, or null
     * if it is acceptable.
     */
    private String problemWith(String nickname, CommandSender sender) {
        NickyMessages messages = messages();
        NicknameManager nicknames = nicknames();
        NickySettings settings = nicknames.settings();
        String plain = AmpersandColors.strip(nickname);

        if (plain.length() < settings.minLength()) {
            return messages.ERROR_NICKNAME_TOO_SHORT
                    .replace("{min}", String.valueOf(settings.minLength()))
                    .replace("{max}", String.valueOf(settings.maxLength()));
        }
        if (plain.length() > settings.maxLength()
                || nickname.length() > NicknameStore.NICKNAME_COLUMN_MAX) {
            return messages.ERROR_NICKNAME_TOO_LONG
                    .replace("{min}", String.valueOf(settings.minLength()))
                    .replace("{max}", String.valueOf(Math.min(
                            settings.maxLength(),
                            NicknameStore.NICKNAME_COLUMN_MAX)));
        }

        Set<Character> codes = NicknameManager.codesUsed(nickname);
        for (char code : codes) {
            if (!AmpersandColors.isCode(code)) {
                return messages.ERROR_NICKNAME_COLOR_INVALID.replace("{code}", String.valueOf(code));
            }
            // Hex and rainbow both sit behind one permission, as before.
            String permission = (code == '!' || code == '#')
                    ? "nicky.color.hex"
                    : "nicky.color." + Character.toLowerCase(code);
            if (!sender.hasPermission(permission)) {
                return messages.ERROR_NICKNAME_COLOR_NO_PERMISSION.replace("{code}", String.valueOf(code));
            }
        }

        if (settings.colorLimit() && !codes.isEmpty()) {
            boolean allowed = false;
            for (int i = codes.size(); i <= 22; i++) {
                if (sender.hasPermission("nicky.limit.color." + i)) {
                    allowed = true;
                    break;
                }
            }
            if (!allowed) {
                return messages.ERROR_NICKNAME_COLOR_TOO_MANY;
            }
        }

        if (!nicknames.isValid(nickname)) {
            return messages.ERROR_NICKNAME_INVALID;
        }

        return null;
    }
}
