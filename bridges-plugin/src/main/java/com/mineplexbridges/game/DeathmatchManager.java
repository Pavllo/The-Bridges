package com.mineplexbridges.game;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.hazards.HazardManager;
import com.mineplexbridges.localization.MessageService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Central objective and the pressure mechanics of the deathmatch. Each one is switched on by the mode. */
public final class DeathmatchManager {

    private static final double OBJECTIVE_RADIUS = 7;

    private static final class Progress {
        int holder = -1;
        int held;
        int deathmatchSeconds;
        double pressure;
        List<int[]> columns;
        int nextColumn;
    }

    private final MessageService messages;
    private final Effects effects;
    private final Map<ArenaInstance, Progress> running = new HashMap<>();

    public DeathmatchManager(MessageService messages, Effects effects) {
        this.messages = messages;
        this.effects = effects;
    }

    public void clear(ArenaInstance arena) {
        running.remove(arena);
    }

    /** The active objective rule of the current phase, or null. */
    private static Ruleset.Objective objective(ArenaInstance arena) {
        Ruleset rules = arena.rules();
        if (arena.state() == GameState.DEATHMATCH && rules.deathmatchObjective.enabled()) {
            return rules.deathmatchObjective;
        }
        return arena.state().isCombat() && rules.centerObjective.enabled() ? rules.centerObjective : null;
    }

    public double objectiveProgress(ArenaInstance arena) {
        Progress progress = running.get(arena);
        Ruleset.Objective objective = objective(arena);
        return progress == null || objective == null ? 0 : Math.min(1, progress.held / (double) objective.holdSeconds());
    }

    public GameTeam objectiveHolder(ArenaInstance arena) {
        Progress progress = running.get(arena);
        return progress == null || progress.holder < 0 || objective(arena) == null ? null : arena.teams().get(progress.holder);
    }

    /** Once a second during combat. Returns the team that won through the objective, or -1. */
    public int tick(ArenaInstance arena) {
        Progress progress = running.computeIfAbsent(arena, k -> new Progress());
        int winner = tickObjective(arena, progress);
        if (arena.state() == GameState.DEATHMATCH) {
            progress.deathmatchSeconds++;
            tickBorder(arena, progress);
            tickPressure(arena, progress);
            if (arena.rules().decay) {
                tickDecay(arena, progress);
            }
        }
        int lightning = arena.rules().lightning;
        if (lightning > 0 && arena.elapsed % lightning == 0) {
            strike(arena);
        }
        return winner;
    }

    private int tickObjective(ArenaInstance arena, Progress progress) {
        Ruleset.Objective objective = objective(arena);
        if (objective == null) {
            return -1;
        }
        double x = HazardManager.centerX(arena);
        double z = HazardManager.centerZ(arena);
        int present = -1;
        for (Participant participant : arena.alive()) {
            Player player = participant.player();
            if (player != null && player.getWorld() == arena.stage().world() && Math.hypot(player.getX() - x, player.getZ() - z) <= OBJECTIVE_RADIUS) {
                if (present >= 0 && present != participant.team) {
                    return -1;
                }
                present = participant.team;
            }
        }
        if (present < 0) {
            progress.held = Math.max(0, progress.held - 1);
            return -1;
        }
        if (present != progress.holder) {
            progress.holder = present;
            progress.held = 0;
        }
        if (++progress.held < objective.holdSeconds()) {
            return -1;
        }
        progress.held = 0;
        GameTeam team = arena.teams().get(present);
        if (objective.wins()) {
            return present;
        }
        messages.send(arena.audience(), "game.objective", "team", team.display());
        for (Participant member : team.members) {
            Player player = member.isAlive() ? member.player() : null;
            if (player != null) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 30, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 60, 0));
                effects.sound(player, "block.beacon.power_select", 0.8f, 1.2f);
            }
        }
        return -1;
    }

    private void tickBorder(ArenaInstance arena, Progress progress) {
        Ruleset.ZoneShrink border = arena.rules().border;
        if (!border.enabled()) {
            return;
        }
        double start = arena.meta().bounds.maxX() - HazardManager.centerX(arena);
        double share = Math.min(1, progress.deathmatchSeconds / (double) border.seconds());
        arena.borderRadius = Math.max(border.finalRadius(), start + (border.finalRadius() - start) * share);
        for (Player player : arena.audience()) {
            WorldBorder shown = player.getWorldBorder();
            if (shown == null || shown == player.getWorld().getWorldBorder()) {
                shown = Bukkit.createWorldBorder();
                shown.setCenter(HazardManager.centerX(arena), HazardManager.centerZ(arena));
                shown.setWarningDistance(4);
                shown.setSize(arena.borderRadius * 2);
                player.setWorldBorder(shown);
            } else {
                shown.changeSize(arena.borderRadius * 2, 20);
            }
        }
    }

    private void tickPressure(ArenaInstance arena, Progress progress) {
        Ruleset.Pressure pressure = arena.rules().pressure;
        if (!pressure.enabled() || progress.deathmatchSeconds % pressure.intervalSeconds() != 0) {
            return;
        }
        progress.pressure += pressure.step();
        for (Participant participant : arena.alive()) {
            Player player = participant.player();
            if (player != null && !arena.inCenter(player.getX(), player.getY(), player.getZ())) {
                player.damage(progress.pressure, DamageSource.builder(DamageType.GENERIC).build());
                messages.actionBar(player, "game.pressure");
            }
        }
    }

    /** Islands crumble column by column from the outer edge inward. */
    private void tickDecay(ArenaInstance arena, Progress progress) {
        if (progress.columns == null) {
            progress.columns = new ArrayList<>();
            Random random = new Random(arena.meta().seed);
            for (MapMetadata.Region island : arena.meta().teamIslands) {
                double radius = island.radius() > 0 ? island.radius() : (island.maxX() - island.minX()) / 2.0;
                double cx = (island.minX() + island.maxX() + 1) / 2.0;
                double cz = (island.minZ() + island.maxZ() + 1) / 2.0;
                for (int x = island.minX(); x <= island.maxX(); x++) {
                    for (int z = island.minZ(); z <= island.maxZ(); z++) {
                        double distance = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                        if (distance <= radius && !arena.inCenter(x + 0.5, arena.meta().minY, z + 0.5)) {
                            progress.columns.add(new int[] {x, z, (int) ((distance + random.nextDouble() * 5) * 100)});
                        }
                    }
                }
            }
            progress.columns.sort(Comparator.comparingInt(c -> -c[2]));
        }
        World world = arena.stage().world();
        int limit = Math.min(progress.columns.size(), progress.nextColumn + arena.rules().decayColumns);
        for (; progress.nextColumn < limit; progress.nextColumn++) {
            int[] column = progress.columns.get(progress.nextColumn);
            if (!world.isChunkLoaded(column[0] >> 4, column[1] >> 4)) {
                continue;
            }
            int top = Math.min(world.getHighestBlockYAt(column[0], column[1]), arena.buildLimit());
            for (int y = top; y >= arena.meta().minY; y--) {
                if (!world.getBlockAt(column[0], y, column[1]).isEmpty()) {
                    world.getBlockAt(column[0], y, column[1]).setType(Material.AIR, false);
                }
            }
            if (progress.nextColumn % 15 == 0) {
                Location at = new Location(world, column[0] + 0.5, top, column[1] + 0.5);
                effects.particles(at, "cloud", 10, 0.6, 0.02);
                effects.soundAt(at, "block.gravel.break", 0.8f, 0.6f);
            }
        }
    }

    private void strike(ArenaInstance arena) {
        List<Participant> alive = arena.alive();
        if (alive.isEmpty()) {
            return;
        }
        Random random = new Random();
        Player near = alive.get(random.nextInt(alive.size())).player();
        if (near == null) {
            return;
        }
        Location at = near.getLocation().add(random.nextInt(17) - 8, 0, random.nextInt(17) - 8);
        at.setY(near.getWorld().getHighestBlockYAt(at) + 1);
        near.getWorld().strikeLightningEffect(at);
        for (Participant participant : alive) {
            Player player = participant.player();
            if (player != null && !participant.isProtected() && player.getWorld() == at.getWorld() && player.getLocation().distanceSquared(at) < 6) {
                player.damage(4, DamageSource.builder(DamageType.LIGHTNING_BOLT).build());
            }
        }
    }
}
