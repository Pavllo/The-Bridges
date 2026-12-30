package com.mineplexbridges.game;

import com.mineplexbridges.abilities.AbilityManager;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.bridges.BridgeManager;
import com.mineplexbridges.combat.CombatManager;
import com.mineplexbridges.config.AbilityDefinition.Trigger;
import com.mineplexbridges.hazards.HazardManager;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.lobby.HotbarService;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.mining.MiningManager;
import com.mineplexbridges.spectator.SpectatorManager;
import com.mineplexbridges.statistics.Stat;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;

/** Enforces the rules of a match on everything players and the world can do. */
public final class GameListener implements Listener {

    private static final Set<PlayerTeleportEvent.TeleportCause> OWN_POWER = Set.of(PlayerTeleportEvent.TeleportCause.ENDER_PEARL,
            PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT);
    private static final Set<EntityPotionEffectEvent.Cause> BREWED = Set.of(EntityPotionEffectEvent.Cause.POTION_DRINK, EntityPotionEffectEvent.Cause.POTION_SPLASH,
            EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.ARROW);

    private final ArenaManager arenas;
    private final GameManager games;
    private final CombatManager combat;
    private final MiningManager mining;
    private final BridgeManager bridges;
    private final AbilityManager abilities;
    private final KitManager kits;
    private final SpectatorManager spectators;
    private final HotbarService hotbar;
    private final HazardManager hazards;
    private final MessageService messages;

    public GameListener(ArenaManager arenas, GameManager games, CombatManager combat, MiningManager mining, BridgeManager bridges, AbilityManager abilities,
                        KitManager kits, SpectatorManager spectators, HotbarService hotbar, HazardManager hazards, MessageService messages) {
        this.arenas = arenas;
        this.games = games;
        this.combat = combat;
        this.mining = mining;
        this.bridges = bridges;
        this.abilities = abilities;
        this.kits = kits;
        this.spectators = spectators;
        this.hotbar = hotbar;
        this.hazards = hazards;
        this.messages = messages;
    }

    /** In an arena but not fighting: waiting, eliminated, visiting, or the match is over. */
    private boolean isPassive(Player player) {
        return arenas.of(player) != null && arenas.fighter(player) == null;
    }

    private void refuse(Player player, Cancellable event, String key) {
        event.setCancelled(true);
        messages.actionBar(player, key);
    }

    // ---------------------------------------------------------------- blocks

    private boolean mayBuild(Player player, Block block) {
        ArenaInstance arena = arenas.of(player);
        Participant participant = arenas.fighter(player);
        return participant != null && block.getWorld() == arena.stage().world() && arena.mayBuild(participant.team, block.getX(), block.getY(), block.getZ());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = arenas.of(player);
        if (arena == null) {
            return;
        }
        Block block = event.getBlockPlaced();
        if (arenas.fighter(player) == null || !arena.rules().place || kits.isKitItem(event.getItemInHand())) {
            event.setCancelled(true);
            return;
        }
        if (!mayBuild(player, block)) {
            refuse(player, event, "game.cannot-build");
            return;
        }
        if (block.getY() > arena.buildLimit()) {
            refuse(player, event, "game.too-high");
            return;
        }
        long key = ArenaInstance.key(block);
        if (!arena.regionsOpen && block.getState(false) instanceof Container && arena.bridgeFootprint.contains(key)) {
            refuse(player, event, "game.bridge-path");
            return;
        }
        if (!arena.rules().ice && isIce(block.getType())) {
            refuse(player, event, "game.not-allowed");
            return;
        }
        arena.placed.add(key);
        arenas.fighter(player).add(Stat.BLOCKS_PLACED, 1);
    }

    private static boolean isIce(Material material) {
        return Tag.ICE.isTagged(material);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = arenas.of(player);
        if (arena == null) {
            return;
        }
        Participant participant = arenas.fighter(player);
        Block block = event.getBlock();
        if (participant == null || !arena.rules().breaking) {
            event.setCancelled(true);
            return;
        }
        if (!mayBuild(player, block)) {
            refuse(player, event, arena.bridgeBlocks.contains(ArenaInstance.key(block)) ? "game.bridge-protected" : "game.cannot-build");
            return;
        }
        if (arena.bridgeBlocks.contains(ArenaInstance.key(block))) {
            bridges.destroyed(arena, block);
            event.setDropItems(false);
            return;
        }
        var drops = mining.mined(arena, participant, block, player.getInventory().getItemInMainHand(), abilities.smelts(participant, arena));
        if (drops != null) {
            event.setDropItems(false);
            drops.forEach(drop -> block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.3, 0.5), drop));
        }
        abilities.fire(player, Trigger.BLOCK_BREAK, null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent event) {
        ArenaInstance arena = arenas.of(event.getPlayer());
        if (arena == null) {
            return;
        }
        if (!mayBuild(event.getPlayer(), event.getBlock()) || event.getBlock().getY() > arena.buildLimit()) {
            refuse(event.getPlayer(), event, "game.cannot-build");
        } else if (event.getBucket() != Material.LAVA_BUCKET && event.getBucket() != Material.POWDER_SNOW_BUCKET) {
            arena.placedWater.add(ArenaInstance.key(event.getBlock()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        ArenaInstance arena = arenas.of(event.getPlayer());
        if (arena != null && !mayBuild(event.getPlayer(), event.getBlock())) {
            refuse(event.getPlayer(), event, "game.cannot-build");
        }
    }

    private ArenaInstance playing(Location at) {
        ArenaInstance arena = arenas.at(at);
        return arena != null && arena.stage() != null ? arena : null;
    }

    /** Whether something may move from one block to another: never out of the arena, never off an island before the bridges open. */
    private static boolean mayMove(ArenaInstance arena, Block from, Block to) {
        if (!arena.meta().bounds.contains(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) || arena.isProtected(to.getX(), to.getY(), to.getZ())
                || arena.bridgeBlocks.contains(ArenaInstance.key(to)) && !arena.rules().bridgesDestroyable) {
            return false;
        }
        return arena.regionsOpen || arena.islandAt(from.getX() + 0.5, from.getY(), from.getZ() + 0.5) == arena.islandAt(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena == null) {
            return;
        }
        if (!mayMove(arena, event.getBlock(), event.getToBlock())) {
            event.setCancelled(true);
        } else if (arena.placedWater.contains(ArenaInstance.key(event.getBlock()))) {
            arena.placedWater.add(ArenaInstance.key(event.getToBlock()));
        }
    }

    private void piston(Block piston, List<Block> blocks, org.bukkit.block.BlockFace direction, Cancellable event) {
        ArenaInstance arena = playing(piston.getLocation());
        if (arena == null) {
            return;
        }
        for (Block block : blocks) {
            Block to = block.getRelative(direction);
            if (!mayMove(arena, piston, block) || !mayMove(arena, piston, to) || arena.bridgeBlocks.contains(ArenaInstance.key(block))) {
                event.setCancelled(true);
                return;
            }
        }
        // Moved blocks count as placed, otherwise a piston would turn placed ore into natural ore.
        for (Block block : blocks) {
            if (arena.placed.remove(ArenaInstance.key(block)) || MiningManager.isOre(block.getType())) {
                arena.placed.add(ArenaInstance.key(block.getRelative(direction)));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent event) {
        piston(event.getBlock(), event.getBlocks(), event.getDirection(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPiston(BlockPistonRetractEvent event) {
        piston(event.getBlock(), event.getBlocks(), event.getDirection(), event);
    }

    private void explosion(Location at, List<Block> blocks, Cancellable event) {
        ArenaInstance arena = playing(at);
        if (arena == null) {
            return;
        }
        if (!arena.state().isPlaying() || !arena.rules().explosions) {
            event.setCancelled(true);
            return;
        }
        int island = arena.islandAt(at.getX(), at.getY(), at.getZ());
        blocks.removeIf(block -> !arena.meta().bounds.contains(block.getX() + 0.5, block.getY(), block.getZ() + 0.5)
                || arena.isProtected(block.getX(), block.getY(), block.getZ()) || arena.bridgeBlocks.contains(ArenaInstance.key(block)) && !arena.rules().bridgesDestroyable
                || !arena.regionsOpen && arena.islandAt(block.getX() + 0.5, block.getY(), block.getZ() + 0.5) != island);
        for (Block block : List.copyOf(blocks)) {
            if (arena.bridgeBlocks.contains(ArenaInstance.key(block))) {
                bridges.destroyed(arena, block);
                block.setType(Material.AIR, false);
                blocks.remove(block);
            }
            arena.placed.remove(ArenaInstance.key(block));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        explosion(event.getLocation(), event.blockList(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        explosion(event.getBlock().getLocation(), event.blockList(), event);
    }

    /** Frost walker and snow golems. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityForm(EntityBlockFormEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena != null && !arena.rules().ice) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena != null && !(event instanceof EntityBlockFormEvent) && isIce(event.getNewState().getType())) {
            event.setCancelled(true);
        }
    }

    /** Maps contain ice, snow and coral that would otherwise melt or die. */
    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        if (playing(event.getBlock().getLocation()) != null && event.getBlock().getType() != Material.FIRE) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena != null && (!arena.state().isPlaying() || arena.bridgeBlocks.contains(ArenaInstance.key(event.getBlock())))) {
            event.setCancelled(true);
        }
    }

    /** Dispensers could place water, TNT or boats across a closed border. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena == null || !(event.getBlock().getBlockData() instanceof org.bukkit.block.data.Directional data)) {
            return;
        }
        Material item = event.getItem().getType();
        if (!mayMove(arena, event.getBlock(), event.getBlock().getRelative(data.getFacing()))
                || !arena.rules().boats && (Tag.ITEMS_BOATS.isTagged(item) || Tag.ITEMS_CHEST_BOATS.isTagged(item)) || !arena.rules().explosions && item == Material.TNT) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- movement

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock() || event instanceof PlayerTeleportEvent) {
            return;
        }
        Player player = event.getPlayer();
        Participant participant = arenas.fighter(player);
        if (participant == null) {
            return;
        }
        ArenaInstance arena = arenas.of(player);
        if (event.getTo().getWorld() != arena.stage().world() || arena.mayStand(participant.team, event.getTo())) {
            return;
        }
        if (arena.mayStand(participant.team, event.getFrom())) {
            // Keep falling players falling; only the sideways step is taken back.
            Location back = event.getFrom().clone();
            back.setY(Math.min(back.getY(), event.getTo().getY()));
            back.setYaw(event.getTo().getYaw());
            back.setPitch(event.getTo().getPitch());
            event.setTo(back.getBlock().isPassable() ? back : event.getFrom());
            long now = System.currentTimeMillis();
            if (now - participant.lastWarning > 2000) {
                participant.lastWarning = now;
                messages.actionBar(player, arena.regionsOpen ? "game.border" : "game.region-closed");
            }
        } else {
            hazards.sendBack(arena, participant, player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (!OWN_POWER.contains(event.getCause())) {
            return;
        }
        ArenaInstance arena = arenas.of(player);
        if (arena == null) {
            return;
        }
        Participant participant = arenas.fighter(player);
        Location to = event.getTo();
        if (participant == null || !arena.mayStand(participant.team, to) || arena.isProtected(to.getBlockX(), to.getBlockY(), to.getBlockZ())
                || !arena.meta().bounds.contains(to.getX(), to.getY(), to.getZ())) {
            refuse(player, event, "game.region-closed");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (arenas.of(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(EntityPortalEvent event) {
        if (playing(event.getEntity().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = player == null ? null : arenas.of(player);
        if (arena == null) {
            return;
        }
        if (event.getEntity() instanceof Boat && !arena.rules().boats || !mayBuild(player, event.getEntity().getLocation().getBlock())) {
            refuse(player, event, "game.not-allowed");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onVehicle(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player player && arenas.of(player) != null
                && (arenas.fighter(player) == null || event.getVehicle() instanceof Boat && !arenas.of(player).rules().boats)) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- damage

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && arenas.of(player) != null) {
            Participant participant = arenas.fighter(player);
            if (participant == null || participant.isProtected() && event.getCause() != EntityDamageEvent.DamageCause.VOID) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        Player attacker = CombatManager.source(event.getDamager());
        if (attacker == null) {
            return;
        }
        if (!(event.getEntity() instanceof Player victim)) {
            ArenaInstance arena = arenas.of(attacker);
            Participant participant = arenas.fighter(attacker);
            if (arena != null && (participant == null || !arena.mayStand(participant.team, event.getEntity().getLocation()))) {
                event.setCancelled(true);
            }
            return;
        }
        if (arenas.of(attacker) == null && arenas.of(victim) == null) {
            return;
        }
        if (attacker == victim) {
            return;
        }
        if (!combat.canHurt(attacker, victim)) {
            event.setCancelled(true);
            return;
        }
        Double fixed = AbilityManager.projectileDamage(event.getDamager());
        if (fixed != null) {
            event.setDamage(fixed);
        } else if (event.getDamager() instanceof Player && !combat.isAbilityDamage()) {
            event.setDamage(Math.max(0, event.getDamage() + abilities.modifier(attacker, "dealt-bonus", 0)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player victim && arenas.fighter(victim) != null) {
            Player attacker = CombatManager.source(event.getDamager());
            if (attacker != null && attacker != victim) {
                combat.hit(attacker, victim, CombatManager.cause(event.getDamager()), event.getFinalDamage());
                abilities.fire(victim, Trigger.DAMAGE_RECEIVED, attacker);
                if (event.getDamager() instanceof Projectile) {
                    abilities.fire(attacker, Trigger.PROJECTILE_HIT, victim);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onKnockback(io.papermc.paper.event.entity.EntityKnockbackEvent event) {
        if (event instanceof com.destroystokyo.paper.event.entity.EntityKnockbackByEntityEvent by && event.getEntity() instanceof Player victim && arenas.fighter(victim) != null
                && CombatManager.source(by.getHitBy()) instanceof Player attacker) {
            double factor = abilities.modifier(victim, "knockback-taken", 1) * abilities.modifier(attacker, "knockback-dealt", 1);
            if (factor != 1) {
                event.setKnockback(event.getKnockback().multiply(new org.bukkit.util.Vector(factor, 1, factor)));
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(EntityCombustByEntityEvent event) {
        if (event.getEntity() instanceof Player victim && CombatManager.source(event.getCombuster()) instanceof Player attacker && attacker != victim
                && (arenas.of(victim) != null || arenas.of(attacker) != null) && !combat.canHurt(attacker, victim)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPrepareAttack(PrePlayerAttackEntityEvent event) {
        if (isPassive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        ArenaInstance arena = arenas.of(player);
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        if (participant == null) {
            return;
        }
        event.deathMessage(null);
        boolean keep = games.died(player, arena, participant);
        event.setKeepInventory(keep);
        event.setKeepLevel(keep);
        if (keep) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        } else {
            event.getDrops().removeIf(kits::isKitItem);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (arenas.of(event.getPlayer()) != null) {
            event.setRespawnLocation(games.respawn(event.getPlayer()));
        }
    }

    // ---------------------------------------------------------------- projectiles and items

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player && isPassive(player)) {
            event.setCancelled(true);
        }
    }

    /** Projectiles vanish instead of acting outside their own arena. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        if (event.getEntity().getShooter() instanceof Player player && arenas.of(player) != null && !arenas.of(player).isHere(event.getEntity().getLocation())) {
            event.setCancelled(true);
            event.getEntity().remove();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBow(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && isPassive(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ArenaInstance arena = arenas.of(player);
        if (arena == null) {
            return;
        }
        boolean right = event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (isPassive(player)) {
            event.setCancelled(true);
            String action = hotbar.action(event.getItem());
            if (action != null && event.getAction() != Action.PHYSICAL && event.getHand() == EquipmentSlot.HAND) {
                hotbar.run(player, action);
            }
            return;
        }
        Block block = event.getClickedBlock();
        Participant participant = arenas.fighter(player);
        if (block != null && (block.getWorld() != arena.stage().world() || !arena.mayStand(participant.team, block.getLocation().add(0.5, 0, 0.5)))) {
            event.setCancelled(true);
            return;
        }
        if (event.getAction() == Action.PHYSICAL || event.getHand() == null) {
            return;
        }
        if (right && block != null && block.getType().isInteractable() && !player.isSneaking()) {
            return;
        }
        if (event.getItem() != null && !arena.rules().boats && (Tag.ITEMS_BOATS.isTagged(event.getItem().getType()) || Tag.ITEMS_CHEST_BOATS.isTagged(event.getItem().getType()))) {
            event.setUseItemInHand(Event.Result.DENY);
            messages.actionBar(player, "game.not-allowed");
            return;
        }
        // A left click on a block is mining, not an ability.
        if (right || event.getAction() == Action.LEFT_CLICK_AIR) {
            boolean used = abilities.click(player, event.getHand(), right ? Trigger.RIGHT_CLICK : Trigger.LEFT_CLICK);
            if (used && kits.isKitItem(event.getItem())) {
                event.setUseItemInHand(Event.Result.DENY);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        ArenaInstance arena = arenas.of(event.getPlayer());
        if (arena == null) {
            return;
        }
        Participant participant = arenas.fighter(event.getPlayer());
        if (participant == null) {
            event.setCancelled(true);
            if (event.getRightClicked() instanceof Player target && event.getHand() == EquipmentSlot.HAND) {
                spectators.teleport(event.getPlayer(), target);
            }
        } else if (!arena.mayStand(participant.team, event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isPassive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isPassive(event.getPlayer()) || arenas.of(event.getPlayer()) != null && kits.isKitItem(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isPassive(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (isPassive(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    /** Kit items stay in the player's own inventory: no chests, no furnaces, no crafting grid. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || arenas.of(player) == null) {
            return;
        }
        if (isPassive(player)) {
            event.setCancelled(true);
            return;
        }
        ItemStack hotkey = event.getHotbarButton() >= 0 ? player.getInventory().getItem(event.getHotbarButton())
                : event.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND ? player.getInventory().getItemInOffHand() : null;
        boolean own = event.getClickedInventory() == player.getInventory();
        boolean container = event.getView().getTopInventory().getType() != InventoryType.CRAFTING;
        if (kits.isKitItem(event.getCurrentItem()) && (event.isShiftClick() && container || event.getAction() == InventoryAction.DROP_ONE_SLOT
                || event.getAction() == InventoryAction.DROP_ALL_SLOT) || !own && (kits.isKitItem(event.getCursor()) || kits.isKitItem(hotkey))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && arenas.of(player) != null && (isPassive(player)
                || kits.isKitItem(event.getOldCursor()) && event.getRawSlots().stream().anyMatch(slot -> slot < event.getView().getTopInventory().getSize()))) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- survival rules

    @EventHandler(ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player && arenas.of(player) != null) {
            ArenaInstance arena = arenas.of(player);
            Material result = event.getRecipe().getResult().getType();
            if (!arena.rules().crafting || !arena.rules().boats && (Tag.ITEMS_BOATS.isTagged(result) || Tag.ITEMS_CHEST_BOATS.isTagged(result))
                    || java.util.Arrays.stream(event.getInventory().getMatrix()).anyMatch(kits::isKitItem)) {
                refuse(player, event, "game.not-allowed");
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        ArenaInstance arena = arenas.of(event.getEnchanter());
        if (arena != null && !arena.rules().enchanting) {
            refuse(event.getEnchanter(), event, "game.not-allowed");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent event) {
        if (event.getEntity() instanceof Player player && arenas.of(player) != null && event.getNewEffect() != null) {
            Participant participant = arenas.fighter(player);
            if (participant == null || !arenas.of(player).rules().potions && BREWED.contains(event.getCause())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ArenaInstance arena = arenas.of(event.getPlayer());
        if (arena != null && (isPassive(event.getPlayer()) || event.getItem().getType() == Material.POTION && !arena.rules().potions)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && arenas.of(player) != null) {
            Participant participant = arenas.fighter(player);
            if (event.getFoodLevel() < player.getFoodLevel() && (participant == null || !arenas.of(player).rules().hunger)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onSmelt(FurnaceStartSmeltEvent event) {
        ArenaInstance arena = playing(event.getBlock().getLocation());
        if (arena != null && arena.rules().smeltingSpeed != 1) {
            event.setTotalCookTime(Math.max(1, (int) Math.round(event.getTotalCookTime() / arena.rules().smeltingSpeed)));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        ArenaInstance arena = playing(event.getLocation());
        if (arena != null && !arena.rules().mobs && Set.of(CreatureSpawnEvent.SpawnReason.NATURAL, CreatureSpawnEvent.SpawnReason.PATROL, CreatureSpawnEvent.SpawnReason.REINFORCEMENTS,
                CreatureSpawnEvent.SpawnReason.RAID, CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER, CreatureSpawnEvent.SpawnReason.SPAWNER).contains(event.getSpawnReason())) {
            event.setCancelled(true);
        }
    }

    /** Beds would only set a spawn point nobody can use. */
    @EventHandler(ignoreCancelled = true)
    public void onBed(PlayerBedEnterEvent event) {
        if (arenas.of(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }
}
