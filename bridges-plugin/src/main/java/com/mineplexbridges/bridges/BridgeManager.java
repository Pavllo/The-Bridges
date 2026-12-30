package com.mineplexbridges.bridges;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.generator.BridgePlan;
import com.mineplexbridges.platform.BlockPalette;
import com.mineplexbridges.platform.SchedulerAdapter;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Raises the bridges, protects them, and rebuilds destroyed parts where the mode allows it. */
public final class BridgeManager {

    private record Broken(UUID match, Location at, BlockData data, long restoreAt) { }

    private final ConfigManager config;
    private final BlockPalette palette;
    private final Effects effects;
    private final SchedulerAdapter scheduler;
    private final List<BridgeAnimation> animations = new ArrayList<>();
    private final Map<ArenaInstance, List<Broken>> broken = new HashMap<>();
    private BukkitTask task;

    public BridgeManager(ConfigManager config, BlockPalette palette, Effects effects, SchedulerAdapter scheduler) {
        this.config = config;
        this.palette = palette;
        this.effects = effects;
        this.scheduler = scheduler;
    }

    /** Remembers where the bridges will stand. Called when the preparation phase begins. */
    public void prepare(ArenaInstance arena) {
        broken.remove(arena);
        for (BridgePlan plan : arena.stage().map().map().bridges()) {
            plan.slices().forEach(slice -> slice.forEach(p -> arena.bridgeFootprint.add(ArenaInstance.key(p.x(), p.y(), p.z()))));
        }
    }

    public void start(ArenaInstance arena, Runnable finished) {
        if (isRunning(arena)) {
            return;
        }
        animations.add(new BridgeAnimation(arena, palette, effects, finished));
        if (task == null) {
            task = scheduler.timer(1, this::tick);
        }
    }

    public boolean isRunning(ArenaInstance arena) {
        return animations.stream().anyMatch(a -> a.arena() == arena);
    }

    public double progress(ArenaInstance arena) {
        return animations.stream().filter(a -> a.arena() == arena).mapToDouble(BridgeAnimation::progress).findFirst().orElse(arena.bridgeBlocks.isEmpty() ? 0 : 1);
    }

    private void tick() {
        int budget = config.get().performance("bridge-blocks-per-tick", 200, 10, 5000);
        for (BridgeAnimation animation : List.copyOf(animations)) {
            if (animation.run(budget)) {
                animations.remove(animation);
            }
        }
        if (animations.isEmpty()) {
            task.cancel();
            task = null;
        }
    }

    /** Called for bridge blocks destroyed by a player or an explosion. */
    public void destroyed(ArenaInstance arena, Block block) {
        if (arena.bridgeBlocks.remove(ArenaInstance.key(block)) && arena.rules().bridgesRegenerate) {
            broken.computeIfAbsent(arena, k -> new ArrayList<>()).add(new Broken(arena.matchId, block.getLocation(), block.getBlockData(),
                    System.currentTimeMillis() + arena.rules().bridgeRegenerationDelay * 1000L));
        }
    }

    /** Once a second for every running match. */
    public void regenerate(ArenaInstance arena) {
        List<Broken> list = broken.get(arena);
        if (list == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Iterator<Broken> it = list.iterator(); it.hasNext();) {
            Broken part = it.next();
            if (!part.match().equals(arena.matchId)) {
                it.remove();
            } else if (part.restoreAt() <= now && part.at().getWorld().getNearbyEntities(part.at().clone().add(0.5, 0.5, 0.5), 0.8, 1.5, 0.8).isEmpty()) {
                part.at().getBlock().setBlockData(part.data(), false);
                arena.bridgeBlocks.add(ArenaInstance.key(part.at().getBlock()));
                effects.particles(part.at().clone().add(0.5, 0.5, 0.5), "wax_on", 3, 0.3, 0);
                it.remove();
            }
        }
    }

    public void clear(ArenaInstance arena) {
        animations.removeIf(a -> a.arena() == arena);
        broken.remove(arena);
    }

    /** Name of the bridge whose corridor contains this position, or null. */
    public String bridgeAt(ArenaInstance arena, int x, int y, int z) {
        if (!arena.bridgeBlocks.contains(ArenaInstance.key(x, y - 1, z)) && !arena.bridgeBlocks.contains(ArenaInstance.key(x, y, z))) {
            return null;
        }
        String best = null;
        double nearest = Double.MAX_VALUE;
        for (BridgePlan plan : arena.stage().map().map().bridges()) {
            double distance = distance(plan, x, z);
            if (distance < nearest) {
                nearest = distance;
                best = plan.id();
            }
        }
        return best;
    }

    private static double distance(BridgePlan plan, int x, int z) {
        int[] a = plan.start();
        int[] b = plan.end();
        double dx = b[0] - a[0];
        double dz = b[2] - a[2];
        double t = Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[2]) * dz) / Math.max(1, dx * dx + dz * dz)));
        return Math.hypot(a[0] + dx * t - x, a[2] + dz * t - z);
    }
}
