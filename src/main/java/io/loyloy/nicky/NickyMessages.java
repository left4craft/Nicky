package io.loyloy.nicky;

import java.util.Objects;

import io.loyloy.nicky.text.AmpersandColors;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * The contents of {@code messages.yml}, kept as raw ampersand markup.
 *
 * <p>The old version translated every message to section-sign text in the
 * constructor and left callers to build the final line with {@code +} and
 * {@link String#replace}. Nicknames were pre-rendered to section-sign text too,
 * so a nickname's colours were baked in before substitution -- which worked, but
 * meant two different colour parsers ran over the same string.
 *
 * <p>Now a message stays markup until it is rendered: placeholders are
 * substituted as markup, and {@link AmpersandColors#format} runs once over the
 * finished line. Hex and rainbow codes inside a nickname survive as a result.
 */
public final class NickyMessages {

    public final String PREFIX;
    public final String PLAYER_JOIN;
    public final String PLAYER_LEAVE;
    public final String ERROR_PLAYER_NOT_FOUND;
    public final String ERROR_SEARCH_TOO_SHORT;
    public final String ERROR_NICKNAME_TOO_SHORT;
    public final String ERROR_NICKNAME_TOO_LONG;
    public final String ERROR_NICKNAME_TAKEN;
    public final String ERROR_NICKNAME_BLACKLISTED;
    public final String ERROR_NICKNAME_INVALID;
    public final String ERROR_NICKNAME_COLOR_INVALID;
    public final String ERROR_NICKNAME_COLOR_NO_PERMISSION;
    public final String ERROR_NICKNAME_COLOR_TOO_MANY;
    public final String ERROR_CHANGE_OWN_PERMISSION;
    public final String ERROR_CHANGE_OTHER_PERMISSION;
    public final String ERROR_REALNAME_PERMISSION;
    public final String ERROR_DELETE_OWN_PERMISSION;
    public final String ERROR_DELETE_OTHER_PERMISSION;
    public final String ERROR_GENERIC_PERMISSION;
    public final String NICKNAME_CHANGED_OWN;
    public final String NICKNAME_CHANGED_OTHER;
    public final String NICKNAME_WAS_CHANGED;
    public final String NICKNAME_DELETED_OWN;
    public final String NICKNAME_DELETED_OTHER;
    public final String NICKNAME_WAS_DELETED;
    public final String REALNAME_NOBODY;
    public final String REALNAME_FOUND;
    public final String REALNAME_FOUND_ENTRY;
    public final String COMMAND_NICK_USAGE_ADMIN;
    public final String COMMAND_NICK_USAGE_PLAYER;
    public final String COMMAND_DELNICK_USAGE_ADMIN;
    public final String COMMAND_DELNICK_USAGE_PLAYER;
    public final String CONFIG_RELOADED;
    public final String HELP_HEADER;
    public final String HELP_FOOTER;
    public final String HELP_COMMAND_NICK;
    public final String HELP_COMMAND_DELNICK;
    public final String HELP_COMMAND_REALNAME;
    public final String HELP_COMMAND_HELP;
    public final String HELP_COMMAND_RELOAD;

    /**
     * Reads every message, preferring an override in {@code config.yml} where
     * one of the historical override keys exists.
     *
     * @param messages the loaded {@code messages.yml}, with the bundled defaults set as fallbacks
     * @param config   the plugin config, checked for legacy overrides
     */
    public NickyMessages(FileConfiguration messages, FileConfiguration config) {
        String configuredPrefix = first(config.get("nicky_prefix"), messages.get("prefix"));
        PREFIX = AmpersandColors.strip(configuredPrefix).isEmpty() ? "" : configuredPrefix + "&r ";

        PLAYER_JOIN = first(config.get("join_message"), messages.get("join"));
        PLAYER_LEAVE = first(config.get("leave_message"), messages.get("leave"));

        ERROR_PLAYER_NOT_FOUND = message(messages, "error_player_not_found");
        ERROR_SEARCH_TOO_SHORT = message(messages, "error_search_too_short");
        ERROR_NICKNAME_TOO_SHORT = message(messages, "error_nickname_too_short");
        ERROR_NICKNAME_TOO_LONG = message(messages, "error_nickname_too_long");
        ERROR_NICKNAME_TAKEN = message(messages, "error_nickname_taken");
        ERROR_NICKNAME_BLACKLISTED = message(messages, "error_nickname_blacklisted");
        ERROR_NICKNAME_INVALID = message(messages, "error_nickname_invalid");
        ERROR_NICKNAME_COLOR_INVALID = message(messages, "error_nickname_color_invalid");
        ERROR_NICKNAME_COLOR_NO_PERMISSION = message(messages, "error_nickname_color_no_permission");
        ERROR_NICKNAME_COLOR_TOO_MANY = message(messages, "error_nickname_color_too_many");
        ERROR_CHANGE_OWN_PERMISSION = message(messages, "error_change_own_permission");
        ERROR_CHANGE_OTHER_PERMISSION = message(messages, "error_change_other_permission");
        ERROR_DELETE_OWN_PERMISSION = message(messages, "error_delete_own_permission");
        ERROR_DELETE_OTHER_PERMISSION = message(messages, "error_delete_other_permission");
        ERROR_REALNAME_PERMISSION = message(messages, "error_realname_permission");
        ERROR_GENERIC_PERMISSION = message(messages, "error_generic_permission");

        COMMAND_NICK_USAGE_ADMIN = message(messages, "command_nick_usage_admin");
        COMMAND_NICK_USAGE_PLAYER = message(messages, "command_nick_usage_player");
        COMMAND_DELNICK_USAGE_ADMIN = message(messages, "command_delnick_usage_admin");
        COMMAND_DELNICK_USAGE_PLAYER = message(messages, "command_delnick_usage_player");
        CONFIG_RELOADED = messages.getString("config_reloaded", "&aConfiguration reloaded!");
        NICKNAME_CHANGED_OWN = message(messages, "nickname_changed_own");
        NICKNAME_CHANGED_OTHER = message(messages, "nickname_changed_other");
        NICKNAME_WAS_CHANGED = message(messages, "nickname_was_changed");
        NICKNAME_DELETED_OWN = message(messages, "nickname_deleted_own");
        NICKNAME_DELETED_OTHER = message(messages, "nickname_deleted_other");
        NICKNAME_WAS_DELETED = message(messages, "nickname_was_deleted");
        REALNAME_NOBODY = message(messages, "realname_nobody");
        REALNAME_FOUND = message(messages, "realname_found");
        REALNAME_FOUND_ENTRY = message(messages, "realname_found_entry");

        HELP_HEADER = message(messages, "help_header");
        HELP_FOOTER = message(messages, "help_footer");
        HELP_COMMAND_NICK = message(messages, "help_command_nick");
        HELP_COMMAND_DELNICK = message(messages, "help_command_delnick");
        HELP_COMMAND_REALNAME = message(messages, "help_command_realname");
        HELP_COMMAND_HELP = message(messages, "help_command_help");
        HELP_COMMAND_RELOAD = message(messages, "help_command_reload");
    }

    /**
     * Renders a message behind the configured prefix.
     *
     * @param template     the raw message markup
     * @param placeholders alternating placeholder name and replacement markup,
     *                     e.g. {@code "nickname", "&aSteve"}
     * @return the rendered line
     */
    public Component prefixed(String template, String... placeholders) {
        return AmpersandColors.format(PREFIX + substitute(template, placeholders));
    }

    /**
     * Renders a message with no prefix -- usage and help lines, which the
     * original sent bare.
     *
     * @param template     the raw message markup
     * @param placeholders alternating placeholder name and replacement markup
     * @return the rendered line
     */
    public Component bare(String template, String... placeholders) {
        return AmpersandColors.format(substitute(template, placeholders));
    }

    private static String substitute(String template, String... placeholders) {
        if (placeholders.length % 2 != 0) {
            throw new IllegalArgumentException("placeholders must be name/value pairs");
        }
        String result = template;
        for (int i = 0; i < placeholders.length; i += 2) {
            result = result.replace("{" + placeholders[i] + "}", placeholders[i + 1]);
        }
        return result;
    }

    private static String message(FileConfiguration config, String key) {
        return Objects.requireNonNull(config.getString(key), "missing message: " + key);
    }

    private static String first(Object... candidates) {
        for (Object candidate : candidates) {
            if (candidate != null) {
                return candidate.toString();
            }
        }
        return "";
    }
}
