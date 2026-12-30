package com.mineplexbridges.integration;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.utilities.Formats;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The values behind the placeholders of PlaceholderAPI and MiniPlaceholders. */
public final class PlaceholderSource {

    public static final List<String> PLAYER = List.of("wins", "losses", "kills", "deaths", "assists", "matches", "kd", "coins", "level", "selected_kit", "arena", "team", "map", "state");
    public static final List<String> GLOBAL = List.of("online", "active_arenas", "waiting_players", "playing_players");

    private final PlayerProfileManager profiles;
    private final ArenaManager arenas;
    private final ConfigManager config;
    private final MessageService messages;

    public PlaceholderSource(PlayerProfileManager profiles, ArenaManager arenas, ConfigManager config, MessageService messages) {
        this.profiles = profiles;
        this.arenas = arenas;
        this.config = config;
        this.messages = messages;
    }

    /** Null when the name is unknown, empty when there is no value for this player. */
    public String value(UUID id, String rawName) {
        String name = rawName.toLowerCase(Locale.ROOT);
        switch (name) {
            case "online":
                return String.valueOf(Bukkit.getOnlinePlayers().size());
            case "active_arenas":
                return String.valueOf(arenas.all().stream().filter(a -> a.state().isPlaying()).count());
            case "waiting_players":
                return String.valueOf(arenas.all().stream().filter(a -> a.state().isJoinable()).mapToInt(a -> a.participants().size()).sum());
            case "playing_players":
                return String.valueOf(arenas.all().stream().filter(a -> a.state().isPlaying()).mapToInt(a -> a.alive().size()).sum());
            default:
        }
        if (!PLAYER.contains(name)) {
            return null;
        }
        PlayerProfile profile = id == null ? null : profiles.get(id);
        if (profile == null) {
            return "";
        }
        ArenaInstance arena = arenas.of(id);
        Participant participant = arena == null ? null : arena.participant(id);
        Player player = Bukkit.getPlayer(id);
        return switch (name) {
            case "kd" -> Formats.ratio(profile.language(), profile.stat(Stat.KILLS), profile.stat(Stat.DEATHS));
            case "coins" -> String.valueOf(profile.coins());
            case "level" -> String.valueOf(config.get().levels().level(profile.experience()));
            case "selected_kit" -> profile.selectedKit() == null ? "" : text(player, Text.of("kit." + profile.selectedKit() + ".name"));
            case "arena" -> arena == null ? "" : arena.id();
            case "team" -> participant == null || arena.team(participant) == null ? "" : text(player, arena.team(participant).display());
            case "map" -> arena == null || arena.stage() == null ? "" : arena.meta().displayName;
            case "state" -> arena == null ? "" : text(player, Text.of("state." + arena.state().name().toLowerCase(Locale.ROOT)));
            default -> String.valueOf(profile.stat(Stat.valueOf(name.toUpperCase(Locale.ROOT))));
        };
    }

    private String text(Player player, Text text) {
        return PlainTextComponentSerializer.plainText().serialize(messages.get(player == null ? Bukkit.getConsoleSender() : player, text.key(), text.args()));
    }
}
