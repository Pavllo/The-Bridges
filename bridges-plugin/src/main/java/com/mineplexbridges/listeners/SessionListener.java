package com.mineplexbridges.listeners;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.economy.RewardManager;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.lobby.LobbyManager;
import com.mineplexbridges.lobby.NpcManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.matchmaking.MatchmakingManager;
import com.mineplexbridges.matchmaking.PartyManager;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.scoreboard.ScoreboardManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;

/** Joining, leaving, chat and command limits. */
public final class SessionListener implements Listener {

    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final GameManager games;
    private final LobbyManager lobby;
    private final NpcManager npcs;
    private final PlayerProfileManager profiles;
    private final PartyManager parties;
    private final MatchmakingManager matchmaking;
    private final ScoreboardManager scoreboards;
    private final RewardManager rewards;
    private final CosmeticManager cosmetics;
    private final Logger logger;
    private Function<Player, Component> chatPrefix = player -> Component.empty();

    public SessionListener(ConfigManager config, MessageService messages, ArenaManager arenas, GameManager games, LobbyManager lobby, NpcManager npcs, PlayerProfileManager profiles,
                           PartyManager parties, MatchmakingManager matchmaking, ScoreboardManager scoreboards, RewardManager rewards,
                           CosmeticManager cosmetics, Logger logger) {
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.games = games;
        this.lobby = lobby;
        this.npcs = npcs;
        this.profiles = profiles;
        this.parties = parties;
        this.matchmaking = matchmaking;
        this.scoreboards = scoreboards;
        this.rewards = rewards;
        this.cosmetics = cosmetics;
        this.logger = logger;
    }

    /** The rank in front of a name, supplied by LuckPerms. */
    public void chatPrefix(Function<Player, Component> prefix) {
        chatPrefix = prefix;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerProfile profile = profiles.get(player);
        if (profile == null) {
            // Only possible when another plugin let the player in although the profile could not be loaded.
            player.kick(messages.get(player, "error.profile"));
            return;
        }
        npcs.show(player);
        resourcePack(player);
        if (games.reconnect(player)) {
            event.joinMessage(null);
            return;
        }
        if (config.get().general().getBoolean("server.lobby-on-join", true)) {
            event.joinMessage(null);
            lobby.send(player);
            messages.send(player, "lobby.welcome", "player", player.getName());
        }
    }

    private void resourcePack(Player player) {
        var visuals = config.get().general();
        String url = visuals.getString("visuals.resource-pack-url", "");
        if (!visuals.getBoolean("visuals.custom-resource-pack", false) || url.isBlank()) {
            return;
        }
        try {
            String hash = visuals.getString("visuals.resource-pack-sha1", "");
            var info = ResourcePackInfo.resourcePackInfo().id(UUID.nameUUIDFromBytes((url + hash).getBytes(java.nio.charset.StandardCharsets.UTF_8))).uri(URI.create(url));
            player.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(info.hash(hash).build()).prompt(messages.get(player, "lobby.resource-pack")).required(false).build());
        } catch (IllegalArgumentException e) {
            logger.warning("config.yml > visuals.resource-pack-url: " + e.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        boolean managed = lobby.isInside(player) || arenas.of(player) != null;
        matchmaking.cancel(player.getUniqueId());
        games.quit(player);
        lobby.left(player);
        parties.quit(player.getUniqueId(), player.getName());
        scoreboards.remove(player);
        rewards.forget(player.getUniqueId());
        if (managed) {
            event.quitMessage(null);
        }
    }

    // ---------------------------------------------------------------- chat

    private boolean wantsChat(Audience audience) {
        PlayerProfile profile = audience instanceof Player player ? profiles.get(player) : null;
        return profile == null || !profile.setting("chat", "on").equals("off");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = arenas.of(player);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (arena == null) {
            if (!lobby.isInside(player)) {
                return;
            }
            // People in a match only see the chat of their arena.
            event.viewers().removeIf(viewer -> viewer instanceof Player other && (arenas.of(other) != null || !other.equals(player) && !wantsChat(other)));
            render(event, "chat.lobby", chatPrefix.apply(player), null, Component.text(text));
            return;
        }
        Participant participant = arena.participant(player.getUniqueId());
        boolean playing = participant != null && participant.isAlive();
        Set<UUID> readers = new HashSet<>();
        String key;
        GameTeam team = arena.team(participant);
        if (arena.state().isJoinable() || arena.state() == GameState.ENDING) {
            key = "chat.arena";
            arena.audience().forEach(p -> readers.add(p.getUniqueId()));
        } else if (!playing) {
            // The dead must not give hints to the living.
            key = "chat.spectator";
            arena.audience().stream().filter(p -> arena.participant(p.getUniqueId()) == null || !arena.participant(p.getUniqueId()).isAlive()).forEach(p -> readers.add(p.getUniqueId()));
        } else {
            String prefix = config.get().general().getString("chat.global-prefix", "!");
            boolean marked = !prefix.isEmpty() && text.startsWith(prefix) && text.length() > prefix.length();
            boolean toTeam = config.get().general().getBoolean("chat.team-chat-default", true) != marked;
            text = marked ? text.substring(prefix.length()).trim() : text;
            key = toTeam ? "chat.team" : "chat.global";
            if (toTeam) {
                team.members.forEach(member -> readers.add(member.id));
            } else {
                arena.audience().forEach(p -> readers.add(p.getUniqueId()));
            }
        }
        event.viewers().removeIf(viewer -> viewer instanceof Player other && !readers.contains(other.getUniqueId()));
        render(event, key, chatPrefix.apply(player), team, Component.text(text));
    }

    /** The bought tag or title of a player, already with the space behind it. */
    private Object badge(Player player, CosmeticDefinition.Category category) {
        CosmeticDefinition cosmetic = cosmetics.selected(player, category);
        return cosmetic == null ? Component.empty() : Text.of("cosmetic-chat." + cosmetic.id());
    }

    private void render(AsyncChatEvent event, String key, Component prefix, GameTeam team, Component text) {
        Object tag = badge(event.getPlayer(), CosmeticDefinition.Category.CHAT_TAG);
        Object title = badge(event.getPlayer(), CosmeticDefinition.Category.TITLE);
        event.renderer((source, name, original, viewer) -> messages.get(viewer instanceof Player reader ? reader : Bukkit.getConsoleSender(), key, "rank", prefix,
                "tag", tag, "title", title, "player", source.getName(), "team", team == null ? Component.empty() : team.display(), "message", text));
    }

    // ---------------------------------------------------------------- commands

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = arenas.of(player);
        if (arena == null || arena.state().isJoinable() || player.hasPermission("bridges.bypass.commands")) {
            return;
        }
        String label = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        List<String> allowed = config.get().general().getStringList("commands.allowed-in-match");
        // A namespaced label such as minecraft:tp must not slip past the list.
        String plain = label.substring(label.indexOf(':') + 1);
        PluginCommand own = Bukkit.getPluginCommand("bridges");
        boolean ours = own != null && Bukkit.getCommandMap().getCommand(label) == own;
        if (!ours && !(allowed.contains(label) || label.contains(":") && allowed.contains(plain) && Bukkit.getCommandMap().getCommand(label) == Bukkit.getCommandMap().getCommand(plain))) {
            event.setCancelled(true);
            messages.send(player, "error.command-blocked");
        }
    }
}
