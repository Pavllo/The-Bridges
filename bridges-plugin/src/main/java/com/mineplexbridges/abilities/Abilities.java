package com.mineplexbridges.abilities;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.combat.CombatManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.mining.MiningManager;
import com.mineplexbridges.platform.AttributeResolver;
import com.mineplexbridges.platform.MaterialResolver;
import com.mineplexbridges.platform.SchedulerAdapter;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The built-in ability types that abilities.yml can use. */
public final class Abilities {

    private final CombatManager combat;
    private final Effects effects;
    private final GadgetManager gadgets;
    private final AttributeResolver attributes;
    private final MaterialResolver materials;
    private final MessageService messages;
    private final SchedulerAdapter scheduler;
    private final Map<String, Ability> types = new HashMap<>();

    public Abilities(CombatManager combat, Effects effects, GadgetManager gadgets, AttributeResolver attributes, MaterialResolver materials,
                     MessageService messages, SchedulerAdapter scheduler) {
        this.combat = combat;
        this.effects = effects;
        this.gadgets = gadgets;
        this.attributes = attributes;
        this.materials = materials;
        this.messages = messages;
        this.scheduler = scheduler;
        types.put("potion", this::potion);
        types.put("attribute", this::attribute);
        types.put("item_supply", this::itemSupply);
        types.put("ore_radar", this::oreRadar);
        types.put("leap", this::leap);
        types.put("throw_item", this::throwItem);
        types.put("throw_tnt", this::throwTnt);
        types.put("shield_bash", this::shieldBash);
        types.put("rapid_bridge", this::rapidBridge);
        types.put("arrow_rain", this::arrowRain);
        types.put("mine", gadgets::mine);
        types.put("turret", gadgets::turret);
        types.put("ender_leap", this::enderLeap);
        types.put("area_effect", this::areaEffect);
        types.put("repair", this::repair);
        types.put("recon", this::recon);
        // These two change other events and are read directly by the listeners.
        types.put("damage_modifier", c -> false);
        types.put("auto_smelt", c -> false);
    }

    public Ability get(String type) {
        return types.get(type);
    }

    public boolean isKnown(String type) {
        return types.containsKey(type);
    }

    static PotionEffectType effect(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        return key == null ? null : Registry.MOB_EFFECT.get(key);
    }

    private boolean potion(AbilityContext c) {
        PotionEffectType type = effect(c.ability().params.getString("effect", "speed"));
        Player receiver = c.ability().params.getBoolean("target", false) ? c.target() : c.player();
        if (type == null || receiver == null || receiver != c.player() && !combat.canHurt(c.player(), receiver)) {
            return false;
        }
        return receiver.addPotionEffect(new PotionEffect(type, (int) (c.number("seconds", 5) * 20), Math.max(0, c.integer("level", 1) - 1), true, false, true));
    }

    private boolean attribute(AbilityContext c) {
        ConfigurationSection section = c.ability().params.getConfigurationSection("attributes");
        if (section == null) {
            return false;
        }
        for (String name : section.getKeys(false)) {
            attributes.apply(c.player(), name, c.ability().id + "_" + name, section.getDouble(name), c.ability().params.getBoolean("multiply", false));
        }
        return true;
    }

    private boolean itemSupply(AbilityContext c) {
        Material material = materials.find(c.ability().params.getString("material", "ARROW"));
        if (material == null || !material.isItem()) {
            return false;
        }
        int owned = 0;
        for (ItemStack item : c.player().getInventory().getContents()) {
            owned += item != null && item.getType() == material ? item.getAmount() : 0;
        }
        int amount = Math.min(c.integer("amount", 1), c.integer("max", 8) - owned);
        if (amount <= 0) {
            return false;
        }
        // A full inventory simply misses out; dropping the rest would let kits produce items for others.
        c.player().getInventory().addItem(new ItemStack(material, amount));
        return true;
    }

    private static Color oreColor(Material ore) {
        String name = ore.name();
        return name.contains("DIAMOND") ? Color.AQUA : name.contains("GOLD") ? Color.YELLOW : name.contains("IRON") ? Color.fromRGB(0xE0C0A0)
                : name.contains("REDSTONE") ? Color.RED : name.contains("LAPIS") ? Color.BLUE : name.contains("EMERALD") ? Color.LIME : Color.GRAY;
    }

    private boolean oreRadar(AbilityContext c) {
        int radius = Math.min(16, c.integer("radius", 10));
        Location at = c.player().getLocation();
        List<Block> ores = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    int bx = at.getBlockX() + x;
                    int by = at.getBlockY() + y;
                    int bz = at.getBlockZ() + z;
                    if (x * x + y * y + z * z > radius * radius || !c.arena().meta().bounds.contains(bx, by, bz) || !at.getWorld().isChunkLoaded(bx >> 4, bz >> 4)) {
                        continue;
                    }
                    Block block = at.getWorld().getBlockAt(bx, by, bz);
                    if (MiningManager.isOre(block.getType()) && !c.arena().placed.contains(ArenaInstance.key(block))
                            && c.arena().mayBuild(c.participant().team, bx, by, bz)) {
                        ores.add(block);
                    }
                }
            }
        }
        if (ores.isEmpty()) {
            messages.actionBar(c.player(), "ability.nothing-found");
            return false;
        }
        ores.sort(Comparator.comparingDouble(b -> b.getLocation().distanceSquared(at)));
        ores.stream().limit(c.integer("max", 24)).forEach(ore -> gadgets.marker(c, ore, oreColor(ore.getType()), c.number("seconds", 6)));
        return true;
    }

    private boolean leap(AbilityContext c) {
        Vector direction = c.player().getLocation().getDirection().setY(0);
        if (direction.lengthSquared() < 0.01) {
            return false;
        }
        c.player().setVelocity(direction.normalize().multiply(c.number("strength", 1.1)).setY(c.number("lift", 0.45)));
        c.player().setFallDistance(0);
        return true;
    }

    private boolean throwItem(AbilityContext c) {
        Material material = materials.resolve(c.ability().item, Material.APPLE);
        Snowball ball = c.player().launchProjectile(Snowball.class, c.player().getLocation().getDirection().multiply(c.number("speed", 1.5)));
        ball.setItem(new ItemStack(material));
        ball.setPersistent(false);
        AbilityManager.projectileDamage(ball, c.number("damage", 2));
        return true;
    }

    private boolean throwTnt(AbilityContext c) {
        if (!c.arena().rules().explosions) {
            return false;
        }
        Location from = c.player().getEyeLocation();
        from.getWorld().spawn(from, TNTPrimed.class, tnt -> {
            tnt.setSource(c.player());
            tnt.setFuseTicks(Math.max(10, c.integer("fuse-ticks", 50)));
            tnt.setYield((float) Math.min(4, c.number("power", 2.5)));
            tnt.setIsIncendiary(false);
            tnt.setPersistent(false);
            tnt.setVelocity(from.getDirection().multiply(c.number("speed", 0.9)));
        });
        return true;
    }

    private boolean shieldBash(AbilityContext c) {
        Vector direction = c.player().getLocation().getDirection().setY(0);
        if (direction.lengthSquared() < 0.01) {
            return false;
        }
        direction.normalize();
        c.player().setVelocity(direction.clone().multiply(c.number("dash", 0.9)).setY(0.15));
        double radius = c.number("radius", 3);
        for (Player victim : c.player().getLocation().getNearbyPlayers(radius)) {
            Vector to = victim.getLocation().subtract(c.player().getLocation()).toVector().setY(0);
            if (victim != c.player() && (to.lengthSquared() < 0.25 || to.normalize().dot(direction) > 0.3)) {
                combat.ability(c.player(), victim, c.number("damage", 2), direction.clone().multiply(c.number("knockback", 1.1)).setY(0.35));
            }
        }
        return true;
    }

    private static ItemStack buildingBlock(Player player) {
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.getType().isBlock() && item.getType().isOccluding() && item.getType().isSolid() && !item.getType().hasGravity()
                    && !MiningManager.isOre(item.getType()) && !(item.getType() == Material.TNT)) {
                return item;
            }
        }
        return null;
    }

    private boolean rapidBridge(AbilityContext c) {
        Player player = c.player();
        BlockFace face = player.getFacing();
        Block start = player.getLocation().getBlock().getRelative(0, -1, 0);
        int placed = 0;
        for (int i = 1; i <= Math.min(10, c.integer("length", 5)); i++) {
            Block block = start.getRelative(face, i);
            ItemStack source = buildingBlock(player);
            boolean allowed = source != null && c.arena().rules().place && c.arena().mayBuild(c.participant().team, block.getX(), block.getY(), block.getZ())
                    && c.arena().mayStand(c.participant().team, block.getLocation());
            if (!allowed) {
                break;
            }
            if (block.isEmpty()) {
                block.setType(source.getType());
                source.subtract();
                c.arena().placed.add(ArenaInstance.key(block));
                c.participant().add(com.mineplexbridges.statistics.Stat.BLOCKS_PLACED, 1);
                placed++;
            }
        }
        if (placed == 0) {
            messages.actionBar(player, "ability.no-blocks");
        }
        return placed > 0;
    }

    private boolean arrowRain(AbilityContext c) {
        int arrows = Math.min(20, c.integer("arrows", 7));
        double spread = c.number("spread", 10);
        Location eye = c.player().getEyeLocation();
        for (int i = 0; i < arrows; i++) {
            Location aim = eye.clone();
            aim.setYaw(eye.getYaw() + (float) ((i - (arrows - 1) / 2.0) * 2 * spread / Math.max(1, arrows - 1)));
            aim.setPitch(Math.max(-90, eye.getPitch() - 6 - i % 3 * 3));
            Arrow arrow = c.player().launchProjectile(Arrow.class, aim.getDirection().multiply(c.number("speed", 1.9)));
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            arrow.setPersistent(false);
            AbilityManager.projectileDamage(arrow, c.number("damage", 1.5));
        }
        return true;
    }

    private boolean enderLeap(AbilityContext c) {
        Player player = c.player();
        double distance = Math.min(24, c.number("distance", 12));
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, direction, distance, org.bukkit.FluidCollisionMode.ALWAYS, true);
        double reach = hit == null ? distance : Math.max(0, hit.getHitPosition().distance(eye.toVector()) - 0.8);
        for (double d = reach; d >= 3; d -= 0.5) {
            Location to = eye.clone().add(direction.clone().multiply(d)).subtract(0, 1, 0);
            Block feet = to.getBlock();
            if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable() && c.arena().mayStand(c.participant().team, to)
                    && !c.arena().isProtected(feet.getX(), feet.getY(), feet.getZ()) && to.getY() > c.arena().meta().minY && to.getY() < c.arena().buildLimit()) {
                Location target = feet.getLocation().add(0.5, 0, 0.5);
                target.setYaw(eye.getYaw());
                target.setPitch(eye.getPitch());
                for (double p = 0; p < d; p += 1) {
                    effects.particles(eye.clone().add(direction.clone().multiply(p)), "portal", 4, 0.2, 0.1);
                }
                player.teleport(target);
                player.setFallDistance(0);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, (int) (c.number("slow-falling", 2) * 20), 0, true, false));
                return true;
            }
        }
        messages.actionBar(player, "ability.no-target");
        return false;
    }

    private boolean areaEffect(AbilityContext c) {
        ConfigurationSection section = c.ability().params.getConfigurationSection("effects");
        double radius = c.number("radius", 6);
        for (int angle = 0; angle < 360; angle += 20) {
            effects.particles(c.player().getLocation().add(Math.cos(Math.toRadians(angle)) * radius * 0.7, 0.4, Math.sin(Math.toRadians(angle)) * radius * 0.7),
                    c.ability().particle, 3, 0.3, 0.02);
        }
        boolean found = false;
        for (Player victim : c.player().getLocation().getNearbyPlayers(radius)) {
            if (section == null || !combat.canHurt(c.player(), victim)) {
                continue;
            }
            for (String name : section.getKeys(false)) {
                PotionEffectType type = effect(name);
                if (type != null) {
                    victim.addPotionEffect(new PotionEffect(type, (int) (Math.min(15, c.number("seconds", 4)) * 20), Math.max(0, section.getInt(name) - 1)));
                }
            }
            combat.ability(c.player(), victim, c.number("damage", 0), null);
            found = true;
        }
        if (!found) {
            messages.actionBar(c.player(), "ability.no-target");
        }
        return found;
    }

    private boolean repair(AbilityContext c) {
        int left = c.integer("items", 1);
        boolean any = false;
        List<ItemStack> candidates = new ArrayList<>(List.of(c.player().getInventory().getItemInMainHand(), c.player().getInventory().getItemInOffHand()));
        candidates.addAll(java.util.Arrays.asList(c.player().getInventory().getArmorContents()));
        candidates.addAll(java.util.Arrays.asList(c.player().getInventory().getStorageContents()));
        for (ItemStack item : candidates) {
            if (left <= 0) {
                break;
            }
            if (item != null && item.getItemMeta() instanceof Damageable meta && meta.hasDamage()) {
                meta.setDamage(Math.max(0, meta.getDamage() - c.integer("durability", 80)));
                item.setItemMeta(meta);
                any = true;
                left--;
            }
        }
        if (!any && c.ability().trigger.isActive()) {
            messages.actionBar(c.player(), "ability.nothing-to-repair");
        }
        return any;
    }

    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    /** Arrow relative to where the player looks. */
    public static String arrow(Location from, Location to) {
        double angle = Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ())) - from.getYaw();
        return ARROWS[Math.floorMod((int) Math.round(angle / 45), 8)];
    }

    private List<Player> enemies(AbilityContext c, double radius) {
        List<Player> list = new ArrayList<>();
        for (Participant other : c.arena().alive()) {
            Player enemy = other.player();
            if (enemy != null && other.team != c.participant().team && enemy.getWorld() == c.player().getWorld()
                    && enemy.getLocation().distanceSquared(c.player().getLocation()) <= radius * radius) {
                list.add(enemy);
            }
        }
        list.sort(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(c.player().getLocation())));
        return list;
    }

    private boolean recon(AbilityContext c) {
        double radius = c.number("radius", 40);
        if (enemies(c, radius).isEmpty()) {
            messages.actionBar(c.player(), "ability.no-target");
            return false;
        }
        show(c, radius, (int) (Math.min(20, c.number("seconds", 8)) * 2));
        return true;
    }

    private void show(AbilityContext c, double radius, int left) {
        if (left <= 0 || !c.participant().isAlive() || !c.player().isOnline() || !c.arena().state().isCombat()) {
            return;
        }
        Component line = Component.empty();
        for (Player enemy : enemies(c, radius).stream().limit(c.integer("max", 5)).toList()) {
            line = line.append(messages.get(c.player(), "ability.recon-entry", "arrow", arrow(c.player().getLocation(), enemy.getLocation()),
                    "distance", (int) enemy.getLocation().distance(c.player().getLocation())));
        }
        c.player().sendActionBar(line);
        scheduler.later(10, () -> show(c, radius, left - 1));
    }
}
