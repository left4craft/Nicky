package io.loyloy.nicky.command;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import io.loyloy.nicky.Nicky;
import io.loyloy.nicky.NickyMessages;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/**
 * {@code /nicky help} and {@code /nicky reload}.
 *
 * <p>Not an {@link AsyncCommand}: help touches nothing, and a reload has to
 * rebuild the connection pool, which belongs on the main thread so nothing else
 * observes a half-swapped plugin.
 */
public final class NickyCommand implements BasicCommand {

    private final Nicky plugin;

    public NickyCommand(Nicky plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "help";

        switch (sub) {
            case "help" -> help(sender);
            case "reload" -> reload(sender);
            default -> help(sender);
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        if (args.length > 1) {
            return List.of();
        }
        String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        return List.of("help", "reload").stream()
                .filter(sub -> sub.startsWith(prefix))
                .filter(sub -> source.getSender().hasPermission("nicky." + sub))
                .toList();
    }

    private void help(CommandSender sender) {
        NickyMessages messages = plugin.messages();

        if (!sender.hasPermission("nicky.help")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_GENERIC_PERMISSION));
            return;
        }

        sender.sendMessage(messages.bare(messages.HELP_HEADER));
        if (sender.hasPermission("nicky.set")) {
            sender.sendMessage(messages.bare(messages.HELP_COMMAND_NICK));
        }
        if (sender.hasPermission("nicky.del")) {
            sender.sendMessage(messages.bare(messages.HELP_COMMAND_DELNICK));
        }
        if (sender.hasPermission("nicky.realname")) {
            sender.sendMessage(messages.bare(messages.HELP_COMMAND_REALNAME));
        }
        sender.sendMessage(messages.bare(messages.HELP_COMMAND_HELP));
        if (sender.hasPermission("nicky.reload")) {
            sender.sendMessage(messages.bare(messages.HELP_COMMAND_RELOAD));
        }
        sender.sendMessage(messages.bare(messages.HELP_FOOTER));
    }

    private void reload(CommandSender sender) {
        NickyMessages messages = plugin.messages();

        if (!sender.hasPermission("nicky.reload")) {
            sender.sendMessage(messages.prefixed(messages.ERROR_GENERIC_PERMISSION));
            return;
        }

        try {
            plugin.reloadNicky();
            sender.sendMessage(plugin.messages().prefixed(plugin.messages().CONFIG_RELOADED));
        } catch (Exception e) {
            sender.sendMessage(Component.text(
                    "Reload failed: " + e.getMessage() + ". Nicky is now disabled -- check the console.",
                    NamedTextColor.RED));
        }
    }
}
