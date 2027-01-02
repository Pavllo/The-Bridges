package com.mineplexbridges.lobby;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.platform.ItemComponentAdapter;
import com.mineplexbridges.platform.MaterialResolver;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.function.BiConsumer;

/** Menu items in the hotbar of the lobby, the waiting room and spectators. The action is stored on the item itself. */
public final class HotbarService {

    public static final String ACTION_TAG = "action";

    private final ConfigManager config;
    private final MessageService messages;
    private final ItemComponentAdapter items;
    private final MaterialResolver materials;
    private BiConsumer<Player, String> actions = (player, action) -> { };

    public HotbarService(ConfigManager config, MessageService messages, ItemComponentAdapter items, MaterialResolver materials) {
        this.config = config;
        this.messages = messages;
        this.items = items;
        this.materials = materials;
    }

    /** Connected once the menus exist. */
    public void actions(BiConsumer<Player, String> handler) {
        actions = handler;
    }

    public void run(Player player, String action) {
        actions.accept(player, action);
    }

    public String action(ItemStack item) {
        return items.tag(item, ACTION_TAG);
    }

    private void put(Player player, int slot, String material, String name, String action) {
        ItemStack item = new ItemStack(materials.resolve(material, Material.PAPER));
        items.describe(item, messages.get(player, "hotbar." + name + ".name"), messages.list(player, "hotbar." + name + ".lore"));
        player.getInventory().setItem(Math.max(0, Math.min(8, slot - 1)), items.tag(item, ACTION_TAG, action));
    }

    public void lobby(Player player) {
        player.getInventory().clear();
        ConfigurationSection section = config.get().lobby().getConfigurationSection("hotbar");
        if (section == null) {
            return;
        }
        for (String name : section.getKeys(false)) {
            if (section.getInt(name + ".slot") > 0) {
                put(player, section.getInt(name + ".slot"), section.getString(name + ".material", "PAPER"), name, section.getString(name + ".action", name));
            }
        }
    }

    public void waiting(Player player, boolean vote) {
        player.getInventory().clear();
        put(player, 1, "CHEST", "kits", "kits");
        put(player, 2, "WHITE_BANNER", "teams", "teams");
        if (vote) {
            put(player, 3, "MAP", "vote", "vote");
        }
        put(player, 9, "OAK_DOOR", "leave", "leave");
    }

    public void spectator(Player player) {
        player.getInventory().clear();
        put(player, 1, "COMPASS", "teleporter", "teleporter");
        put(player, 2, "PAPER", "match", "match");
        put(player, 3, "SPYGLASS", "spectate", "spectate");
        put(player, 5, "NETHER_STAR", "play_again", "play");
        put(player, 9, "OAK_DOOR", "leave", "leave");
    }
}
