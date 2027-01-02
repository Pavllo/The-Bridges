package com.mineplexbridges.gui;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.platform.ItemComponentAdapter;
import com.mineplexbridges.platform.MaterialResolver;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/** Creates menus in one common look and refuses every way of taking items out of them. */
public final class GUIManager implements Listener {

    /** Content area of a menu with six rows. */
    private static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};

    public record Entry(ItemStack item, Runnable action) { }

    private final ConfigManager config;
    private final MessageService messages;
    private final ItemComponentAdapter items;
    private final MaterialResolver materials;
    private final Effects effects;
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public GUIManager(ConfigManager config, MessageService messages, ItemComponentAdapter items, MaterialResolver materials, Effects effects) {
        this.config = config;
        this.messages = messages;
        this.items = items;
        this.materials = materials;
        this.effects = effects;
    }

    // ---------------------------------------------------------------- building

    public Menu create(Player player, String id, int rows, Object... args) {
        Menu menu = new Menu(id, player, rows, messages.get(player, "gui." + id + ".title", args));
        ItemStack border = filler("border");
        ItemStack accent = filler("accent");
        for (int slot = 0; slot < menu.size(); slot++) {
            int row = slot / 9;
            int column = slot % 9;
            if (row == 0 || row == rows - 1 || column == 0 || column == 8) {
                boolean corner = (row == 0 || row == rows - 1) && (column == 0 || column == 8);
                menu.set(slot, corner ? accent : border);
            }
        }
        return menu;
    }

    private ItemStack filler(String name) {
        ItemStack item = new ItemStack(materials.resolve(config.get().guis().getString("theme." + name), Material.GRAY_STAINED_GLASS_PANE));
        item.editMeta(meta -> meta.setHideTooltip(true));
        return item;
    }

    public void open(Player player, Menu menu) {
        player.openInventory(menu.getInventory());
        effects.sound(player, "ui.button.click", 0.35f, 1.2f);
    }

    public boolean isOpen(Player player, String id) {
        return player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu && menu.id.equals(id);
    }

    /** An icon by its name in guis.yml, or by material. */
    public ItemStack icon(Player player, String icon, Component name, List<Component> lore) {
        var guis = config.get().guis();
        String material = guis.getString("icons." + icon, guis.getString("theme." + icon, icon));
        ItemStack item = new ItemStack(materials.resolve(material, Material.PAPER));
        if (!item.getType().isItem() || item.isEmpty()) {
            item = new ItemStack(Material.PAPER);
        }
        items.describe(item, name, lore);
        if (config.get().general().getBoolean("visuals.custom-item-textures", false)) {
            items.model(item, guis.getString("models." + icon));
        }
        return item;
    }

    /** Uses {@code key.name} and {@code key.lore}. */
    public ItemStack icon(Player player, String icon, String key, Object... args) {
        return icon(player, icon, messages.get(player, key + ".name", args), messages.list(player, key + ".lore", args));
    }

    /**
     * Like {@link #icon(Player, String, String, Object...)} with extra lines, usually the status and the action. It has
     * its own name because an overload would also catch calls whose first argument name is a string.
     */
    public ItemStack iconWithStatus(Player player, String icon, String key, String statusKey, Object... args) {
        List<Component> lore = new ArrayList<>(messages.list(player, key + ".lore", args));
        lore.addAll(messages.list(player, statusKey, args));
        return icon(player, icon, messages.get(player, key + ".name", args), lore);
    }

    public ItemStack head(Player player, UUID owner, String key, Object... args) {
        ItemStack item = icon(player, "PLAYER_HEAD", key, args);
        Player online = Bukkit.getPlayer(owner);
        if (online != null) {
            item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(online.getPlayerProfile()));
        }
        return item;
    }

    public ItemStack selected(ItemStack item, boolean selected) {
        return items.glow(item, selected);
    }

    public void back(Player player, Menu menu, Runnable to) {
        menu.set(menu.size() - (to == null ? 5 : 6), icon(player, "close", "gui.close"), click -> player.closeInventory());
        if (to != null) {
            menu.set(menu.size() - 4, icon(player, "back", "gui.back"), click -> to.run());
        }
    }

    /** Fills the content area and adds page buttons. */
    public void page(Player player, Menu menu, List<Entry> entries, int page, IntConsumer reopen) {
        int pages = Math.max(1, (entries.size() + CONTENT.length - 1) / CONTENT.length);
        int current = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < CONTENT.length; i++) {
            int index = current * CONTENT.length + i;
            if (index < entries.size()) {
                Entry entry = entries.get(index);
                menu.set(CONTENT[i], entry.item(), entry.action() == null ? null : click -> entry.action().run());
            }
        }
        if (entries.isEmpty()) {
            menu.set(22, icon(player, "close", "gui.empty"));
        }
        if (current > 0) {
            menu.set(menu.size() - 8, icon(player, "previous", "gui.previous", "page", current, "pages", pages), click -> reopen.accept(current - 1));
        }
        if (current < pages - 1) {
            menu.set(menu.size() - 2, icon(player, "next", "gui.next", "page", current + 2, "pages", pages), click -> reopen.accept(current + 1));
        }
    }

    // ---------------------------------------------------------------- protection

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu menu)) {
            return;
        }
        // Covers shift, number keys, double click, off hand, drop and creative actions in both inventories.
        event.setCancelled(true);
        event.setResult(org.bukkit.event.Event.Result.DENY);
        if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(menu.viewer) || event instanceof InventoryCreativeEvent
                || event.getClickedInventory() != menu.getInventory() || !(event.isLeftClick() || event.isRightClick())) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastClick.put(player.getUniqueId(), now);
        if (last != null && now - last < Math.max(0, config.get().guis().getLong("click-delay-millis", 120))) {
            return;
        }
        // Menus may open another inventory, which must not happen inside the click event.
        Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(GUIManager.class), () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory() == menu.getInventory()) {
                menu.click(event.getSlot(), event.getClick());
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Menu) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHopper(InventoryMoveItemEvent event) {
        if (event.getSource().getHolder(false) instanceof Menu || event.getDestination().getHolder(false) instanceof Menu) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastClick.remove(event.getPlayer().getUniqueId());
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                player.closeInventory();
            }
        }
    }
}
