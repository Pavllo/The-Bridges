package com.mineplexbridges.lobby;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.platform.MaterialResolver;
import com.mineplexbridges.statistics.LeaderboardService;
import com.mineplexbridges.storage.PlayerRepository;
import com.mineplexbridges.utilities.Formats;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Figures, their holograms and the leaderboard walls of the main lobby. */
public final class NpcManager {

    private record Npc(Entity entity, String action) { }

    private final Plugin plugin;
    private final ConfigManager config;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final LeaderboardService leaderboards;
    private final MaterialResolver materials;
    private NpcProvider provider;
    private final Map<UUID, Npc> npcs = new HashMap<>();
    private final List<Hologram> holograms = new ArrayList<>();
    private Map<String, Location> points = Map.of();

    public NpcManager(Plugin plugin, ConfigManager config, MessageService messages, ArenaManager arenas, LeaderboardService leaderboards,
                      MaterialResolver materials, NpcProvider provider) {
        this.plugin = plugin;
        this.config = config;
        this.messages = messages;
        this.arenas = arenas;
        this.leaderboards = leaderboards;
        this.materials = materials;
        this.provider = provider;
    }

    public void provider(NpcProvider value) {
        clear();
        provider = value;
        spawn();
    }

    public void points(Map<String, Location> value) {
        points = value;
        spawn();
    }

    /** After a reload, when figures or texts may have changed. */
    public void respawn() {
        spawn();
    }

    private void spawn() {
        clear();
        if (!config.get().lobby().getBoolean("npcs.enabled", true)) {
            return;
        }
        points.forEach((name, at) -> {
            at.getWorld().getChunkAt(at).addPluginChunkTicket(plugin);
            if (name.startsWith("board_")) {
                String category = name.substring(6);
                holograms.add(new Hologram(at.clone().add(0, 0.6, 0), language -> board(language, category)));
                return;
            }
            ConfigurationSection section = config.get().lobby().getConfigurationSection("npcs.points." + name);
            if (section == null) {
                return;
            }
            Entity entity = provider.spawn(at, name, item(section.getString("helmet")), item(section.getString("hand")));
            npcs.put(entity.getUniqueId(), new Npc(entity, section.getString("action", name)));
            holograms.add(new Hologram(at.clone().add(0, 2.35, 0), language -> label(language, name, section.getString("action", name))));
        });
        Bukkit.getOnlinePlayers().forEach(this::show);
    }

    private ItemStack item(String material) {
        Material found = materials.find(material);
        return found == null || !found.isItem() ? null : new ItemStack(found);
    }

    private Component label(String language, String name, String action) {
        if (action.startsWith("play")) {
            String mode = action.length() > 5 ? action.substring(5).trim() : null;
            List<ArenaInstance> matching = arenas.all().stream().filter(a -> a.definition.enabled && (mode == null || a.rules().id.equals(mode))).toList();
            return messages.in(language, "hologram.mode", "title", Text.of("npc." + name), "players", matching.stream().mapToInt(a -> a.participants().size()).sum(),
                    "arenas", matching.size());
        }
        return messages.in(language, "hologram.service", "title", Text.of("npc." + name), "text", Text.of("npc-text." + name));
    }

    private Component board(String language, String category) {
        Component text = messages.in(language, "hologram.board-title", "category", Text.of("category." + category));
        int rank = 1;
        for (PlayerRepository.Ranked entry : leaderboards.top(category)) {
            text = text.append(Component.newline()).append(messages.in(language, "hologram.board-line", "rank", rank++, "player", entry.name(),
                    "value", Formats.number(language, entry.value())));
        }
        return rank > 1 ? text : text.append(Component.newline()).append(messages.in(language, "hologram.board-empty"));
    }

    /** Every few seconds; also restores figures that another plugin removed. */
    public void refresh() {
        if (points.isEmpty()) {
            return;
        }
        boolean damaged = npcs.values().stream().anyMatch(npc -> !npc.entity().isValid()) || holograms.stream().anyMatch(h -> !h.isValid());
        if (damaged) {
            spawn();
        } else {
            holograms.forEach(Hologram::refresh);
        }
    }

    public void show(Player player) {
        String language = messages.language(player);
        holograms.forEach(hologram -> hologram.show(plugin, player, language));
    }

    public String action(Entity entity) {
        Npc npc = npcs.get(entity.getUniqueId());
        return npc == null ? null : npc.action();
    }

    public int count() {
        return npcs.size();
    }

    public void clear() {
        npcs.values().forEach(npc -> provider.remove(npc.entity()));
        npcs.clear();
        holograms.forEach(Hologram::remove);
        holograms.clear();
    }
}
