package com.mineplexbridges.loot;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.platform.MaterialResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Container;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Fills the chests of the central island from the loot tables. */
public final class LootManager {

    private final ConfigManager config;
    private final MaterialResolver materials;

    public LootManager(ConfigManager config, MaterialResolver materials) {
        this.config = config;
        this.materials = materials;
    }

    /** Replaces the contents of every central chest. Returns how many were filled. */
    public int fill(ArenaInstance arena) {
        Random random = new Random(arena.matchId.getMostSignificantBits() ^ arena.elapsed);
        int filled = 0;
        for (MapMetadata.Loot spot : arena.meta().loot) {
            if (arena.stage().world().getBlockAt(spot.x(), spot.y(), spot.z()).getState(false) instanceof Container container) {
                Inventory inventory = container.getInventory();
                inventory.clear();
                for (ItemStack item : roll(spot.tier(), random)) {
                    int slot = random.nextInt(inventory.getSize());
                    while (inventory.getItem(slot) != null) {
                        slot = (slot + 1) % inventory.getSize();
                    }
                    inventory.setItem(slot, item);
                }
                filled++;
            }
        }
        return filled;
    }

    public List<ItemStack> roll(String tier, Random random) {
        YamlConfiguration table = config.get().loot().get(tier.toLowerCase(java.util.Locale.ROOT));
        if (table == null) {
            table = config.get().loot().get("common");
        }
        List<ItemStack> items = new ArrayList<>();
        if (table == null) {
            return items;
        }
        List<Map<?, ?>> entries = new ArrayList<>(table.getMapList("entries"));
        int rolls = Math.min(20, range(String.valueOf(table.get("rolls", "3")), random));
        for (int i = 0; i < rolls && !entries.isEmpty(); i++) {
            int total = entries.stream().mapToInt(LootManager::weight).sum();
            int pick = random.nextInt(Math.max(1, total));
            for (Map<?, ?> entry : entries) {
                pick -= weight(entry);
                if (pick < 0) {
                    ItemStack item = item(entry, random);
                    if (item != null) {
                        items.add(item);
                    }
                    // One entry never appears twice in the same chest.
                    entries.remove(entry);
                    break;
                }
            }
        }
        return items;
    }

    private static int weight(Map<?, ?> entry) {
        return entry.get("weight") instanceof Number n ? Math.max(0, n.intValue()) : 1;
    }

    private ItemStack item(Map<?, ?> entry, Random random) {
        Material material = materials.find(String.valueOf(entry.get("material")));
        if (material == null || !material.isItem() || material.isAir()) {
            return null;
        }
        Object amount = entry.get("amount");
        ItemStack item = new ItemStack(material, Math.max(1, Math.min(material.getMaxStackSize(), range(amount == null ? "1" : amount.toString(), random))));
        if (entry.get("enchantments") instanceof Map<?, ?> levels) {
            item.editMeta(meta -> levels.forEach((name, level) -> {
                Enchantment enchantment = enchantment(String.valueOf(name));
                if (enchantment != null && level instanceof Number n) {
                    if (meta instanceof EnchantmentStorageMeta book) {
                        book.addStoredEnchant(enchantment, n.intValue(), true);
                    } else {
                        meta.addEnchant(enchantment, n.intValue(), true);
                    }
                }
            }));
        }
        return item;
    }

    public static Enchantment enchantment(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(java.util.Locale.ROOT));
        return key == null ? null : io.papermc.paper.registry.RegistryAccess.registryAccess().getRegistry(io.papermc.paper.registry.RegistryKey.ENCHANTMENT).get(key);
    }

    static int range(String text, Random random) {
        String[] parts = text.trim().split("-");
        try {
            int from = Integer.parseInt(parts[0].trim());
            int to = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : from;
            return from >= to ? from : from + random.nextInt(to - from + 1);
        } catch (NumberFormatException e) {
            return 1;
        }
    }
}
