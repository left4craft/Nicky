package io.loyloy.nicky;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import io.loyloy.nicky.api.NicknameService;
import io.loyloy.nicky.storage.NicknameStore;
import io.loyloy.nicky.text.AmpersandColors;
import net.kyori.adventure.text.Component;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Everything Nicky knows about nicknames.
 *
 * <p>This replaces the old {@code Nick} class and the static fields it hung off
 * {@code Nicky}. Those had two problems worth naming: {@code Nick} captured
 * {@code Nicky.getNickDatabase()} into a {@code static final} field at class
 * load, so a reload that swapped the database left every {@code Nick} pointing
 * at the closed one; and the online-nickname map was a plain
 * {@link java.util.HashMap} written from both the main thread and the async
 * command threads.
 *
 * <p>Nicknames are handled as ampersand markup end to end and rendered exactly
 * once, at the point of display.
 */
public final class NicknameManager implements NicknameService {

    private final Nicky plugin;
    private final NicknameStore store;
    private final NickySettings settings;

    /** The markup each online player may show. */
    private final Map<UUID, String> online = new ConcurrentHashMap<>();

    NicknameManager(Nicky plugin, NicknameStore store, NickySettings settings) {
        this.plugin = plugin;
        this.store = store;
        this.settings = settings;
    }

    // -- NicknameService ---------------------------------------------------

    @Override
    public Optional<String> rawNickname(UUID uuid) {
        return Optional.ofNullable(online.get(uuid));
    }

    @Override
    public Optional<Component> nickname(UUID uuid) {
        return rawNickname(uuid).map(raw -> AmpersandColors.format(formatForServer(raw)));
    }

    @Override
    public Optional<String> plainNickname(UUID uuid) {
        return rawNickname(uuid).map(raw -> AmpersandColors.strip(formatForServer(raw)));
    }

    @Override
    public Optional<String> loadNickname(UUID uuid) {
        return Optional.ofNullable(store.downloadNick(uuid.toString()));
    }

    // -- loading -----------------------------------------------------------

    /**
     * Reads a player's nickname from storage and caches it. Blocks; call from an
     * async thread.
     *
     * @param player the player
     * @return the raw markup, or empty if they have none
     */
    public Optional<String> load(OfflinePlayer player) {
        String raw = store.downloadNick(player.getUniqueId().toString());
        if (raw == null) {
            online.remove(player.getUniqueId());
            return Optional.empty();
        }

        // Blacklisted nicknames are dropped on sight rather than shown until
        // someone notices, matching the old load() behaviour.
        Player onlinePlayer = player.getPlayer();
        if (isBlacklisted(raw) && (onlinePlayer == null || !onlinePlayer.hasPermission("nicky.noblacklist"))) {
            remove(player);
            return Optional.empty();
        }

        if (onlinePlayer == null) {
            return Optional.of(raw); // left while it loaded
        }

        String shown = shown(raw, onlinePlayer::hasPermission);
        online.put(player.getUniqueId(), shown);
        return Optional.of(shown);
    }

    /**
     * Drops a player's cached nickname, on quit or before a re-read.
     *
     * @param player the player
     */
    public void unload(OfflinePlayer player) {
        online.remove(player.getUniqueId());
        store.removeFromCache(player.getUniqueId().toString());
    }

    /**
     * Applies a nickname to a player's display name and, when configured, their
     * player list entry. Must run on the main thread.
     *
     * @param player the online player
     */
    public void applyDisplay(Player player) {
        Optional<Component> nickname = nickname(player.getUniqueId());

        if (settings.displayName()) {
            player.displayName(nickname.orElse(null));
        }
        if (settings.updateTabList()) {
            player.playerListName(nickname.orElse(null));
        }
    }

    // -- mutation ----------------------------------------------------------

    /**
     * Stores a nickname. Blocks; call from an async thread.
     *
     * @param player   the target
     * @param nickname the raw markup, already validated
     */
    public void set(OfflinePlayer player, String nickname) {
        String uuid = player.getUniqueId().toString();
        String name = player.getName() != null ? player.getName() : uuid;

        String stored = formatForDatabase(nickname);
        store.uploadNick(uuid, stored, name);
        online.put(player.getUniqueId(), stored);
    }

    /**
     * Removes a nickname. Blocks; call from an async thread.
     *
     * @param player the target
     */
    public void remove(OfflinePlayer player) {
        store.deleteNick(player.getUniqueId().toString());
        online.remove(player.getUniqueId());
    }

    /**
     * Records the player's current username against their nickname row.
     *
     * @param player the player
     */
    public void refreshUsername(Player player) {
        store.updatePlayerName(player.getUniqueId().toString(), player.getName());
    }

    // -- formatting and validation ----------------------------------------

    /**
     * Turns a stored nickname into the markup that is actually displayed: the
     * configured prefix, the nickname, then a reset so following text is not
     * tinted by it.
     *
     * @param nickname the stored markup
     * @return the display markup
     */
    public String formatForServer(String nickname) {
        return settings.nickPrefix() + stripInvalid(nickname) + "&r";
    }

    /**
     * Trims a nickname to what the {@code nick} column will hold and drops
     * disallowed characters.
     *
     * @param nickname the raw markup
     * @return the storable markup
     */
    public String formatForDatabase(String nickname) {
        String trimmed = nickname.length() > NicknameStore.NICKNAME_COLUMN_MAX
                ? nickname.substring(0, Math.min(nickname.length(), settings.maxLength() + 1))
                : nickname;
        return stripInvalid(trimmed);
    }

    /**
     * Checks a nickname against the blacklist, ignoring colours and case.
     *
     * @param nickname the raw markup
     * @return whether it contains a blacklisted substring
     */
    public boolean isBlacklisted(String nickname) {
        String plain = AmpersandColors.strip(nickname).toLowerCase(Locale.ROOT);
        for (String word : settings.blacklist()) {
            if (plain.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks length and character rules.
     *
     * @param nickname the raw markup
     * @return whether the nickname is acceptable
     */
    public boolean isValid(String nickname) {
        String plain = AmpersandColors.strip(nickname);

        if (plain.length() < settings.minLength()
                || plain.length() > settings.maxLength()
                || nickname.length() > NicknameStore.NICKNAME_COLUMN_MAX) {
            return false;
        }

        String disallowed = settings.characters();
        if (disallowed.isEmpty()) {
            return true;
        }

        Pattern pattern = Pattern.compile(disallowed);
        for (char c : plain.toCharArray()) {
            if (c != '&' && pattern.matcher(String.valueOf(c)).matches()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds who holds a nickname, ignoring colours. Blocks; call from an async
     * thread.
     *
     * @param nickname the raw markup
     * @return the owner, or empty if unclaimed or if uniqueness is off
     */
    public Optional<UUID> owner(String nickname) {
        if (!settings.unique()) {
            return Optional.empty();
        }
        return Optional.ofNullable(store.getOwner(formatForDatabase(nickname)));
    }

    /**
     * Searches stored nicknames by substring. Blocks; call from an async thread.
     *
     * @param search the substring
     * @return matching rows, empty if none
     */
    public java.util.List<NicknameStore.SearchedPlayer> search(String search) {
        return store.searchNicks(search);
    }

    /**
     * What a player may show of their stored nickname. A rank can end, and the
     * colours it allowed end with it. The nickname stays stored as it was, so
     * they come back with the rank.
     *
     * @param raw           the stored markup
     * @param hasPermission the player's permissions
     * @return the same markup, or only its text if it uses a code they may not
     */
    static String shown(String raw, Predicate<String> hasPermission) {
        boolean allowed = codesUsed(raw).stream()
                .filter(code -> code != '&') // not a colour
                .allMatch(code -> hasPermission.test(permission(code)));
        // Doubled, or an ampersand in the text could start a colour again.
        return allowed ? raw : AmpersandColors.strip(raw).replace("&", "&&");
    }

    /**
     * The permission a formatting code needs.
     *
     * @param code the character after an ampersand
     * @return the permission
     */
    public static String permission(char code) {
        // Hex and rainbow both sit behind one permission.
        return code == '!' || code == '#'
                ? "nicky.color.hex"
                : "nicky.color." + Character.toLowerCase(code);
    }

    /**
     * Collects the distinct formatting codes used in a nickname. An escaped
     * ampersand counts as one, and what follows it as text.
     *
     * @param nickname the raw markup
     * @return the characters that followed an ampersand
     */
    public static Set<Character> codesUsed(String nickname) {
        Set<Character> codes = new HashSet<>();
        int index = -1;
        while ((index = nickname.indexOf('&', index + 1)) != -1) {
            if (index == nickname.length() - 1) {
                break;
            }
            codes.add(nickname.charAt(++index));
        }
        return codes;
    }

    private String stripInvalid(String nickname) {
        String disallowed = settings.characters();
        if (disallowed.isEmpty()) {
            return nickname;
        }

        Pattern pattern = Pattern.compile(disallowed);
        StringBuilder builder = new StringBuilder(nickname.length());
        for (char c : nickname.toCharArray()) {
            if (c == '&' || !pattern.matcher(String.valueOf(c)).matches()) {
                builder.append(c);
            }
        }
        return builder.toString();
    }

    /**
     * The settings this manager was built with.
     *
     * @return the settings snapshot
     */
    public NickySettings settings() {
        return settings;
    }

    NicknameStore store() {
        return store;
    }

    Nicky plugin() {
        return plugin;
    }
}
