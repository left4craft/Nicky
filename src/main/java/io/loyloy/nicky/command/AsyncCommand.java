package io.loyloy.nicky.command;

import io.loyloy.nicky.NicknameManager;
import io.loyloy.nicky.Nicky;
import io.loyloy.nicky.NickyMessages;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/**
 * A command whose body runs off the main thread.
 *
 * <p>Every Nicky command touches the database, so none of them may run inline.
 * The old {@code NickyCommandExecutor} did the same thing; this version also
 * gives the body a way back onto the main thread, which the old one needed --
 * it called {@code Player#setDisplayName} from the async task.
 */
abstract class AsyncCommand implements BasicCommand {

    protected final Nicky plugin;

    AsyncCommand(Nicky plugin) {
        this.plugin = plugin;
    }

    /**
     * Runs the command. Already off the main thread.
     *
     * @param sender who ran it
     * @param args   the arguments, label excluded
     */
    protected abstract void run(CommandSender sender, String[] args);

    @Override
    public final void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                run(sender, args);
            } catch (Exception e) {
                sender.sendMessage(Component.text(
                        "Something went wrong running that command. Check the console.",
                        NamedTextColor.RED));
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Command failed", e);
            }
        });
    }

    /**
     * Schedules work back on the main thread, for anything that touches a live
     * player.
     *
     * @param runnable the work
     */
    protected void sync(Runnable runnable) {
        plugin.getServer().getScheduler().runTask(plugin, runnable);
    }

    protected NicknameManager nicknames() {
        return plugin.nicknames();
    }

    protected NickyMessages messages() {
        return plugin.messages();
    }
}
