package com.mineplexbridges.platform;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.UseCooldownComponent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Item names, lore, hidden attributes, custom models and cooldown overlays. */
public final class ItemComponentAdapter {

    private final String namespace;

    public ItemComponentAdapter(String namespace) {
        this.namespace = namespace;
    }

    /** Minecraft shows custom names and lore in italics unless told otherwise. */
    public static Component plain(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public ItemStack describe(ItemStack item, Component name, List<Component> lore) {
        item.editMeta(meta -> {
            if (name != null) {
                meta.displayName(plain(name));
            }
            if (lore != null) {
                meta.lore(lore.stream().map(ItemComponentAdapter::plain).toList());
            }
            meta.addItemFlags(ItemFlag.values());
        });
        return item;
    }

    public ItemStack glow(ItemStack item, boolean glow) {
        item.editMeta(meta -> meta.setEnchantmentGlintOverride(glow ? Boolean.TRUE : null));
        return item;
    }

    /** Uses a resource pack model; without the pack the vanilla item is shown because the base material stays the same. */
    public ItemStack model(ItemStack item, String model) {
        NamespacedKey key = model == null || model.isBlank() ? null : NamespacedKey.fromString(model);
        if (key != null) {
            item.editMeta(meta -> meta.setItemModel(key));
        }
        return item;
    }

    public ItemStack tag(ItemStack item, String key, String value) {
        item.editMeta(meta -> meta.getPersistentDataContainer().set(new NamespacedKey(namespace, key), PersistentDataType.STRING, value));
        return item;
    }

    public String tag(ItemStack item, String key) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) {
            return null;
        }
        return item.getItemMeta().getPersistentDataContainer().get(new NamespacedKey(namespace, key), PersistentDataType.STRING);
    }

    /** Gives the item its own cooldown group, so the overlay does not appear on ordinary items of the same material. */
    public ItemStack cooldownGroup(ItemStack item, String group) {
        ItemMeta meta = item.getItemMeta();
        UseCooldownComponent component = meta.getUseCooldown();
        component.setCooldownGroup(new NamespacedKey(namespace, group));
        component.setCooldownSeconds(0.05f);
        meta.setUseCooldown(component);
        item.setItemMeta(meta);
        return item;
    }

    public void showCooldown(Player player, String group, int ticks) {
        player.setCooldown(Key.key(namespace, group), ticks);
    }
}
