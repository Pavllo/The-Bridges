package com.mineplexbridges.hazards;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.bridges.BridgeManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Region borders, dangerous water, the void and the closing border. Runs a few times per second for all arenas. */
public final class HazardManager {

    private final ArenaManager arenas;
    private final BridgeManager bridges;
    private final MessageService messages;
    private final Effects effects;
    private final CosmeticManager cosmetics;

    public HazardManager(ArenaManager arenas, BridgeManager bridges, MessageService messages, Effects effects, CosmeticManager cosmetics) {
        this.arenas = arenas;
        this.bridges = bridges;
        this.messages = messages;
        this.effects = effects;
        this.cosmetics = cosmetics;
    }

    public void tick() {
        for (ArenaInstance arena : arenas.all()) {
            if (arena.state().isPlaying()) {
                for (Participant participant : arena.alive()) {
                    Player player = participant.player();
                    if (player != null && !player.isDead()) {
                        check(arena, participant, player);
                    }
                }
            } else if (arena.stage() != null && arena.state().isJoinable()) {
                keepInPavilion(arena);
            }
        }
    }

    private static void keepInPavilion(ArenaInstance arena) {
        for (Participant participant : arena.participants()) {
            Player player = participant.player();
            if (player != null && player.getGameMode() != GameMode.SPECTATOR && (player.getWorld() != arena.stage().world()
                    || player.getY() < arena.meta().waiting.y() - 8 || player.getLocation().distanceSquared(arena.stage().at(arena.meta().waiting)) > 2500)) {
                player.setFallDistance(0);
                player.teleport(arena.stage().at(arena.meta().waiting));
            }
        }
    }

    private void check(ArenaInstance arena, Participant participant, Player player) {
        Location at = player.getLocation();
        if (at.getWorld() != arena.stage().world()) {
            // Another plugin or command moved the player out of the match.
            player.teleport(participant.lastSafe != null ? participant.lastSafe : arena.spawn(participant));
            return;
        }
        if (at.getY() < arena.meta().voidY && arena.rules().voidDeath) {
            kill(player);
            return;
        }
        if (!arena.mayStand(participant.team, at)) {
            sendBack(arena, participant, player);
            return;
        }
        if (player.isOnGround() && !player.isInWater() && at.getBlock().getRelative(0, -1, 0).isSolid()) {
            participant.lastSafe = at;
        }
        crossing(arena, participant, at);
        cosmetics.bridges(arena, player);
        water(arena, participant, player, at);
        border(arena, participant, player, at);
    }

    /** Ends a fall. This damage type cannot be blocked by totems or armour. */
    public static void kill(Player player) {
        player.damage(10_000, DamageSource.builder(DamageType.OUT_OF_WORLD).build());
    }

    public void sendBack(ArenaInstance arena, Participant participant, Player player) {
        Location back = participant.lastSafe != null && arena.mayStand(participant.team, participant.lastSafe) ? participant.lastSafe : arena.spawn(participant);
        player.leaveVehicle();
        player.setFallDistance(0);
        player.setVelocity(new Vector());
        player.teleport(back);
        warn(participant, player, arena.regionsOpen ? "game.border" : "game.region-closed");
    }

    private void warn(Participant participant, Player player, String key) {
        long now = System.currentTimeMillis();
        if (now - participant.lastWarning > 2000) {
            participant.lastWarning = now;
            messages.actionBar(player, key);
            effects.sound(player, "block.note_block.bass", 0.6f, 0.7f);
        }
    }

    private void crossing(ArenaInstance arena, Participant participant, Location at) {
        if (!arena.regionsOpen || !arena.inCenter(at.getX(), at.getY(), at.getZ())) {
            return;
        }
        String bridge = bridges.bridgeAt(arena, at.getBlockX(), at.getBlockY(), at.getBlockZ());
        if (bridge != null && participant.crossed.add(bridge)) {
            participant.add(Stat.BRIDGES_CROSSED, 1);
            arena.log("BRIDGE", participant.id, null);
        }
    }

    private static boolean isWater(Block block) {
        return block.getType() == Material.WATER || block.getType() == Material.BUBBLE_COLUMN || block.getType() == Material.KELP || block.getType() == Material.KELP_PLANT
                || block.getType() == Material.SEAGRASS || block.getType() == Material.TALL_SEAGRASS || block.getBlockData() instanceof Waterlogged w && w.isWaterlogged();
    }

    private void water(ArenaInstance arena, Participant participant, Player player, Location at) {
        Ruleset rules = arena.rules();
        double damage = arena.regionsOpen ? rules.waterDamageLater : rules.waterDamage;
        if (damage <= 0 || participant.isProtected() || !player.isInWater() && !player.isInsideVehicle()) {
            return;
        }
        Block feet = at.getBlock();
        Block water = isWater(feet) ? feet : isWater(feet.getRelative(0, -1, 0)) ? feet.getRelative(0, -1, 0) : isWater(feet.getRelative(0, 1, 0)) ? feet.getRelative(0, 1, 0) : null;
        if (water == null) {
            return;
        }
        boolean placed = arena.placedWater.contains(ArenaInstance.key(water));
        boolean sea = water.getY() <= arena.meta().waterY && !arena.isSafeWater(water.getX(), water.getY(), water.getZ());
        if (placed ? !rules.placedWaterHurts : !sea) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - participant.lastWaterDamage < rules.waterInterval * 50L) {
            return;
        }
        participant.lastWaterDamage = now;
        player.damage(damage, DamageSource.builder(DamageType.DROWN).build());
        effects.sound(player, "entity.player.hurt_drown", 0.7f, 1);
        if (rules.waterWarning) {
            warn(participant, player, "game.water");
        }
        if (rules.waterKnockback > 0 && !player.isDead() && participant.lastSafe != null && participant.lastSafe.getWorld() == at.getWorld()) {
            Vector home = participant.lastSafe.toVector().subtract(at.toVector()).setY(0);
            if (home.lengthSquared() > 0.5) {
                player.setVelocity(home.normalize().multiply(rules.waterKnockback).setY(0.3));
            }
        }
    }

    private void border(ArenaInstance arena, Participant participant, Player player, Location at) {
        if (arena.borderRadius <= 0 || Math.max(Math.abs(at.getX() - centerX(arena)), Math.abs(at.getZ() - centerZ(arena))) <= arena.borderRadius) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - participant.lastWaterDamage >= 1000) {
            participant.lastWaterDamage = now;
            player.damage(arena.rules().border.damage(), DamageSource.builder(DamageType.OUTSIDE_BORDER).build());
            warn(participant, player, "game.outside-border");
        }
    }

    public static double centerX(ArenaInstance arena) {
        return arena.meta().centralIsland == null ? arena.meta().spectator.x() : arena.meta().centralIsland.centerX();
    }

    public static double centerZ(ArenaInstance arena) {
        return arena.meta().centralIsland == null ? arena.meta().spectator.z() : arena.meta().centralIsland.centerZ();
    }
}
