package com.mineplexbridges.abilities;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.combat.CombatManager;
import com.mineplexbridges.game.Effects;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Temporary things abilities leave in the world: mines, turrets and ore markers. They are display entities without
 * collision, driven by one shared timer, and disappear with their lifetime, their owner or the match.
 */
public final class GadgetManager {

    private enum Kind { MINE, TURRET, MARKER }

    private static final class Gadget {
        Kind kind;
        ArenaInstance arena;
        UUID match;
        UUID owner;
        Entity entity;
        long armedAt;
        long expiresAt;
        long nextShot;
        double radius;
        double damage;
        double knockback;
        long shotDelay;
    }

    private static final int MAX_PER_PLAYER = 3;

    private final Plugin plugin;
    private final CombatManager combat;
    private final Effects effects;
    private final List<Gadget> gadgets = new ArrayList<>();

    public GadgetManager(Plugin plugin, CombatManager combat, Effects effects) {
        this.plugin = plugin;
        this.combat = combat;
        this.effects = effects;
    }

    private static BlockDisplay display(Location at, BlockData data, float width, float height) {
        return at.getWorld().spawn(at, BlockDisplay.class, display -> {
            display.setBlock(data);
            display.setPersistent(false);
            display.setTransformation(new Transformation(new Vector3f(-width / 2, 0, -width / 2), new AxisAngle4f(), new Vector3f(width, height, width), new AxisAngle4f()));
        });
    }

    private Gadget create(AbilityContext c, Kind kind, Entity entity, double lifetime) {
        Gadget gadget = new Gadget();
        gadget.kind = kind;
        gadget.arena = c.arena();
        gadget.match = c.arena().matchId;
        gadget.owner = c.player().getUniqueId();
        gadget.entity = entity;
        gadget.radius = c.number("radius", 3);
        gadget.damage = c.number("damage", 2);
        gadget.knockback = c.number("knockback", 0);
        gadget.expiresAt = System.currentTimeMillis() + (long) (lifetime * 1000);
        gadgets.add(gadget);
        return gadget;
    }

    /** The ground in front of the player's feet, or null when nothing can stand there. */
    private static Location ground(Player player) {
        Block feet = player.getLocation().getBlock();
        if (!feet.isPassable() || feet.isLiquid() || !feet.getRelative(0, -1, 0).getType().isSolid()) {
            return null;
        }
        return feet.getLocation().add(0.5, 0, 0.5);
    }

    public boolean mine(AbilityContext c) {
        Location at = ground(c.player());
        if (at == null || full(c.player(), Kind.MINE)) {
            return false;
        }
        Gadget gadget = create(c, Kind.MINE, display(at, Material.HEAVY_WEIGHTED_PRESSURE_PLATE.createBlockData(), 0.8f, 0.8f), c.number("lifetime", 60));
        gadget.armedAt = System.currentTimeMillis() + (long) (c.number("arm-seconds", 2) * 1000);
        return true;
    }

    public boolean turret(AbilityContext c) {
        Location at = ground(c.player());
        if (at == null || full(c.player(), Kind.TURRET)) {
            return false;
        }
        Gadget gadget = create(c, Kind.TURRET, display(at, Material.DISPENSER.createBlockData(), 0.7f, 0.9f), c.number("lifetime", 12));
        gadget.shotDelay = (long) (1000 / Math.max(0.1, c.number("shots-per-second", 1)));
        return true;
    }

    private boolean full(Player player, Kind kind) {
        return gadgets.stream().filter(g -> g.kind == kind && g.owner.equals(player.getUniqueId())).count() >= MAX_PER_PLAYER;
    }

    /** Glowing outline of a block that only this player can see. */
    public void marker(AbilityContext c, Block block, Color color, double seconds) {
        BlockDisplay display = block.getWorld().spawn(block.getLocation().add(0.5, 0.05, 0.5), BlockDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setBlock(block.getBlockData());
            d.setPersistent(false);
            d.setGlowing(true);
            d.setGlowColorOverride(color);
            d.setTransformation(new Transformation(new Vector3f(-0.45f, 0, -0.45f), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
        });
        c.player().showEntity(plugin, display);
        create(c, Kind.MARKER, display, seconds);
    }

    /** Every five ticks. */
    public void tick() {
        long now = System.currentTimeMillis();
        for (Gadget gadget : List.copyOf(gadgets)) {
            Player owner = org.bukkit.Bukkit.getPlayer(gadget.owner);
            var participant = gadget.arena.participant(gadget.owner);
            if (now >= gadget.expiresAt || owner == null || participant == null || !participant.isAlive() || !gadget.arena.matchId.equals(gadget.match)
                    || !gadget.entity.isValid()) {
                remove(gadget);
                continue;
            }
            if (gadget.kind == Kind.MARKER || !gadget.arena.state().isCombat()) {
                continue;
            }
            Location at = gadget.entity.getLocation().add(0, 0.5, 0);
            if (gadget.kind == Kind.MINE && now >= gadget.armedAt) {
                if (!targets(owner, at, 1.2).isEmpty()) {
                    effects.particles(at, "explosion", 1, 0, 0);
                    effects.soundAt(at, "entity.generic.explode", 0.8f, 1.4f);
                    for (Player victim : targets(owner, at, gadget.radius)) {
                        combat.ability(owner, victim, gadget.damage, push(at, victim, gadget.knockback));
                    }
                    remove(gadget);
                }
            } else if (gadget.kind == Kind.TURRET && now >= gadget.nextShot) {
                Player victim = targets(owner, at, gadget.radius).stream().filter(p -> sees(at, p))
                        .min(java.util.Comparator.comparingDouble(p -> p.getLocation().distanceSquared(at))).orElse(null);
                if (victim != null) {
                    gadget.nextShot = now + gadget.shotDelay;
                    Vector step = victim.getEyeLocation().subtract(at).toVector().multiply(1 / 6.0);
                    for (int i = 1; i <= 6; i++) {
                        effects.particles(at.clone().add(step.clone().multiply(i)), "crit", 1, 0, 0);
                    }
                    effects.soundAt(at, "entity.arrow.shoot", 0.6f, 1.6f);
                    combat.ability(owner, victim, gadget.damage, null);
                }
            }
        }
    }

    private static boolean sees(Location from, Player target) {
        Vector direction = target.getEyeLocation().subtract(from).toVector();
        return direction.lengthSquared() < 0.01 || from.getWorld().rayTraceBlocks(from, direction, direction.length(), org.bukkit.FluidCollisionMode.NEVER, true) == null;
    }

    static Vector push(Location from, Player victim, double strength) {
        if (strength <= 0) {
            return null;
        }
        Vector away = victim.getLocation().subtract(from).toVector().setY(0);
        away = away.lengthSquared() < 0.01 ? new Vector(0, 0, 0) : away.normalize().multiply(strength);
        return away.setY(0.35);
    }

    private List<Player> targets(Player owner, Location at, double radius) {
        return at.getWorld().getNearbyPlayers(at, radius).stream().filter(p -> combat.canHurt(owner, p)).toList();
    }

    private void remove(Gadget gadget) {
        gadget.entity.remove();
        gadgets.remove(gadget);
    }

    public void clear(UUID owner) {
        List.copyOf(gadgets).stream().filter(g -> g.owner.equals(owner)).forEach(this::remove);
    }

    public void clear(ArenaInstance arena) {
        List.copyOf(gadgets).stream().filter(g -> g.arena == arena).forEach(this::remove);
    }

    public int count() {
        return gadgets.size();
    }
}
