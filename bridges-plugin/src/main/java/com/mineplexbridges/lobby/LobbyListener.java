package com.mineplexbridges.lobby;

import org.bukkit.GameMode;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Protects the main lobby and connects its hotbar and figures to the menus. */
public final class LobbyListener implements Listener {

    private final LobbyManager lobby;
    private final HotbarService hotbar;
    private final NpcManager npcs;

    public LobbyListener(LobbyManager lobby, HotbarService hotbar, NpcManager npcs) {
        this.lobby = lobby;
        this.hotbar = hotbar;
        this.npcs = npcs;
    }

    /** Administrators in creative mode with the permission may build. */
    private boolean isGuarded(Player player) {
        return lobby.isInside(player) && !(player.getGameMode() == GameMode.CREATIVE && player.hasPermission("bridges.bypass.build"));
    }

    private void guard(Player player, Cancellable event) {
        if (isGuarded(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onStand(PlayerArmorStandManipulateEvent event) {
        guard(event.getPlayer(), event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            guard(player, event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakByEntityEvent event) {
        if (event.getRemover() instanceof Player player) {
            guard(player, event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventory(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            guard(player, event);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && lobby.isInside(player) || npcs.action(event.getEntity()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && isGuarded(player)) {
            event.setCancelled(true);
            click(player, event.getEntity());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && lobby.isInside(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (lobby.isLobbyWorld(event.getLocation().getWorld()) && event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWeather(WeatherChangeEvent event) {
        if (event.toWeatherState() && lobby.isWeatherClear() && lobby.isLobbyWorld(event.getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (lobby.isLobbyWorld(event.getLocation().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        if (lobby.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent event) {
        if (lobby.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    /** Water and lava stay where the lobby was built. */
    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (lobby.isLobbyWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!isGuarded(player)) {
            return;
        }
        String action = hotbar.action(event.getItem());
        if (action != null || event.getAction() == Action.PHYSICAL && event.getClickedBlock() != null && event.getClickedBlock().getBlockData() instanceof Farmland
                || event.getClickedBlock() != null && event.getClickedBlock().getType().isInteractable()) {
            event.setCancelled(true);
        }
        if (action != null && event.getAction() != Action.PHYSICAL && event.getHand() == EquipmentSlot.HAND) {
            hotbar.run(player, action);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onEntity(PlayerInteractEntityEvent event) {
        if (isGuarded(event.getPlayer())) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) {
                click(event.getPlayer(), event.getRightClicked());
            }
        }
    }

    private void click(Player player, Entity entity) {
        String action = npcs.action(entity);
        if (action != null) {
            hotbar.run(player, action);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (lobby.isInside(event.getPlayer())) {
            event.setRespawnLocation(lobby.spawn());
        }
    }
}
