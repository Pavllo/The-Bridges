package com.mineplexbridges.kits;

import com.mineplexbridges.api.event.BridgesKitSelectedEvent;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.AbilityDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.KitDefinition;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.config.Settings;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.loot.LootManager;
import com.mineplexbridges.platform.ItemComponentAdapter;
import com.mineplexbridges.platform.MaterialResolver;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.team.TeamManager;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Which kits a player can use, and what a kit puts into the inventory. */
public final class KitManager {

    /** Item tag listing the abilities an item carries. */
    public static final String ABILITY_TAG = "ability";
    /** Items that belong to the kit itself: they cannot be dropped, stored or taken by others. */
    public static final String KIT_TAG = "kit-item";

    private final ConfigManager config;
    private final PlayerProfileManager profiles;
    private final ItemComponentAdapter items;
    private final MaterialResolver materials;
    private final MessageService messages;

    public KitManager(ConfigManager config, PlayerProfileManager profiles, ItemComponentAdapter items, MaterialResolver materials, MessageService messages) {
        this.config = config;
        this.profiles = profiles;
        this.items = items;
        this.materials = materials;
        this.messages = messages;
    }

    public KitDefinition get(String id) {
        return id == null ? null : config.get().kits().get(id);
    }

    public List<KitDefinition> available(Ruleset rules) {
        return config.get().kits().values().stream().filter(kit -> rules == null ? kit.enabled : kit.isAvailableIn(rules)).toList();
    }

    public boolean owns(Player player, KitDefinition kit) {
        if (kit.isFree() || !kit.permission.isBlank() && player.hasPermission(kit.permission)) {
            return true;
        }
        PlayerProfile profile = profiles.get(player);
        return profile != null && profile.ownsKit(kit.id, System.currentTimeMillis());
    }

    /** Stores the choice. Returns false if the kit is locked, not allowed in the arena, or another plugin objected. */
    public boolean select(Player player, KitDefinition kit, ArenaInstance arena) {
        PlayerProfile profile = profiles.get(player);
        if (profile == null || !kit.enabled || !owns(player, kit) || arena != null && !kit.isAvailableIn(arena.rules())) {
            return false;
        }
        if (arena != null && !arena.state().isJoinable()) {
            return false;
        }
        if (!new BridgesKitSelectedEvent(player, kit.id).callEvent()) {
            return false;
        }
        profile.selectedKit(kit.id);
        // Remembered per category, so switching between classic and modern arenas keeps both choices.
        profile.putSetting("kit." + kit.category.toLowerCase(java.util.Locale.ROOT), kit.id);
        if (arena != null) {
            arena.participant(player.getUniqueId()).kit = kit.id;
        }
        return true;
    }

    /** The stored choice if it can be used here, otherwise the default of the mode, otherwise any free kit. */
    public String resolve(Player player, Ruleset rules) {
        PlayerProfile profile = profiles.get(player);
        List<String> wishes = new ArrayList<>();
        if (profile != null) {
            wishes.add(profile.selectedKit());
            rules.kitCategories.forEach(category -> wishes.add(profile.setting("kit." + category.toLowerCase(java.util.Locale.ROOT), "")));
        }
        wishes.add(rules.defaultKit);
        available(rules).forEach(kit -> wishes.add(kit.id));
        for (String wish : wishes) {
            KitDefinition kit = get(wish);
            if (kit != null && kit.isAvailableIn(rules) && owns(player, kit)) {
                return kit.id;
            }
        }
        return null;
    }

    public List<AbilityDefinition> abilities(String kitId) {
        KitDefinition kit = get(kitId);
        if (kit == null) {
            return List.of();
        }
        Settings settings = config.get();
        return kit.abilities.stream().map(settings.abilities()::get).filter(java.util.Objects::nonNull).toList();
    }

    /** Starting items are handed out once per match; ability items come back after every death. */
    public void give(Player player, ArenaInstance arena, Participant participant) {
        KitDefinition kit = get(participant.kit);
        ItemStack cap = TeamManager.cap(arena.team(participant));
        player.getInventory().setHelmet(items.tag(cap, KIT_TAG, "cap"));
        if (kit == null) {
            return;
        }
        if (!participant.kitGiven) {
            participant.kitGiven = true;
            startingItems(kit).forEach(item -> player.getInventory().addItem(item));
        }
        abilityItems(player, kit).forEach(item -> player.getInventory().addItem(item));
    }

    public List<ItemStack> startingItems(KitDefinition kit) {
        List<ItemStack> list = new ArrayList<>();
        for (KitDefinition.StartItem start : kit.items) {
            Material material = materials.find(start.material());
            if (material == null || !material.isItem() || material.isAir()) {
                continue;
            }
            ItemStack item = new ItemStack(material, Math.max(1, Math.min(material.getMaxStackSize(), start.amount())));
            item.editMeta(meta -> {
                meta.setUnbreakable(start.unbreakable());
                start.enchantments().forEach((name, level) -> {
                    Enchantment enchantment = LootManager.enchantment(name);
                    if (enchantment != null) {
                        meta.addEnchant(enchantment, level, true);
                    }
                });
            });
            list.add(item);
        }
        return list;
    }

    /** One item per material; two abilities on the same material share it with different clicks. */
    public List<ItemStack> abilityItems(Player viewer, KitDefinition kit) {
        Map<String, List<AbilityDefinition>> byItem = new LinkedHashMap<>();
        for (AbilityDefinition ability : abilities(kit.id)) {
            if (ability.givesItem) {
                byItem.computeIfAbsent(ability.item, k -> new ArrayList<>()).add(ability);
            }
        }
        List<ItemStack> list = new ArrayList<>();
        byItem.forEach((material, abilities) -> {
            ItemStack item = new ItemStack(materials.resolve(material, Material.BLAZE_ROD));
            var name = messages.get(viewer, "ability-item.name", "ability", com.mineplexbridges.localization.Text.of("ability." + abilities.get(0).id + ".name"));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (AbilityDefinition ability : abilities) {
                lore.addAll(messages.list(viewer, "ability-item.lore", "ability", com.mineplexbridges.localization.Text.of("ability." + ability.id + ".name"),
                        "trigger", com.mineplexbridges.localization.Text.of("trigger." + ability.trigger.name().toLowerCase(java.util.Locale.ROOT)),
                        "seconds", (long) ability.cooldown));
            }
            items.describe(item, name, lore);
            items.tag(item, KIT_TAG, kit.id);
            items.tag(item, ABILITY_TAG, String.join(",", abilities.stream().map(a -> a.id).toList()));
            item.editMeta(meta -> meta.setMaxStackSize(1));
            items.cooldownGroup(item, "ability_" + abilities.get(0).id);
            if (config.get().general().getBoolean("visuals.custom-item-textures", false)) {
                items.model(item, abilities.get(0).params.getString("model"));
            }
            list.add(item);
        });
        return list;
    }

    public boolean isKitItem(ItemStack item) {
        return items.tag(item, KIT_TAG) != null;
    }
}
