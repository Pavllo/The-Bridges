package com.mineplexbridges.maps;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.platform.SchedulerAdapter;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;

/**
 * Writes maps into existing worlds, section by section, within a time and block budget per tick. One shared task
 * works through the queue; nothing runs while the queue is empty.
 */
public final class StructurePaster {

    public static final class Job {
        final World world;
        final LoadedMap map;
        final boolean clearAir;
        final String owner;
        public final CompletableFuture<Boolean> done = new CompletableFuture<>();
        private final int total;
        private int position;
        private int cell;
        private long changed;
        private volatile boolean cancelled;
        private Chunk ticket;

        Job(World world, LoadedMap map, boolean clearAir, String owner) {
            this.world = world;
            this.map = map;
            this.clearAir = clearAir;
            this.owner = owner;
            BlockVolume v = map.map().blocks();
            total = ((v.maxX() >> 4) - (v.minX() >> 4) + 1) * ((v.maxZ() >> 4) - (v.minZ() >> 4) + 1) * ((v.maxY() >> 4) - (v.minY() >> 4) + 1);
        }

        public String owner() {
            return owner;
        }

        public double progress() {
            return total == 0 ? 1 : position / (double) total;
        }

        public long changed() {
            return changed;
        }

        public void cancel() {
            cancelled = true;
        }
    }

    private final Plugin plugin;
    private final ConfigManager config;
    private final SchedulerAdapter scheduler;
    private final Deque<Job> queue = new ArrayDeque<>();
    private BukkitTask task;

    public StructurePaster(Plugin plugin, ConfigManager config, SchedulerAdapter scheduler) {
        this.plugin = plugin;
        this.config = config;
        this.scheduler = scheduler;
    }

    /**
     * @param clearAir also remove blocks where the map has air; needed to repair a region, usually unwanted for a first paste
     */
    public Job paste(World world, LoadedMap map, boolean clearAir, String owner) {
        BlockVolume v = map.map().blocks();
        if (v.minY() < world.getMinHeight() || v.maxY() >= world.getMaxHeight() + 32) {
            throw new IllegalArgumentException("The structure does not fit between the height limits of this world");
        }
        Job job = new Job(world, map, clearAir, owner);
        queue.add(job);
        if (task == null) {
            task = scheduler.timer(1, this::tick);
        }
        return job;
    }

    public Job current() {
        return queue.peek();
    }

    public int queued() {
        return queue.size();
    }

    private void tick() {
        long deadline = System.nanoTime() + config.get().performance("paste-milliseconds-per-tick", 12, 1, 45) * 1_000_000L;
        int budget = config.get().performance("paste-blocks-per-tick", 4000, 50, 100_000);
        while (!queue.isEmpty() && budget > 0 && System.nanoTime() < deadline) {
            Job job = queue.peek();
            if (job.cancelled || job.position >= job.total) {
                queue.remove();
                release(job);
                job.done.complete(!job.cancelled);
                continue;
            }
            budget -= step(job, budget, deadline);
        }
        if (queue.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    private void release(Job job) {
        if (job.ticket != null) {
            job.ticket.removePluginChunkTicket(plugin);
            job.ticket = null;
        }
    }

    /** Works on one 16³ section and returns the number of changed blocks. */
    private int step(Job job, int budget, long deadline) {
        BlockVolume v = job.map.map().blocks();
        int layers = (v.maxY() >> 4) - (v.minY() >> 4) + 1;
        int width = (v.maxX() >> 4) - (v.minX() >> 4) + 1;
        int column = job.position / layers;
        int sx = (v.minX() >> 4) + column % width;
        int sz = (v.minZ() >> 4) + column / width;
        int sy = (v.minY() >> 4) + job.position % layers;
        short[] section = v.section(sx, sy, sz);
        if (section == null && !job.clearAir || sy << 4 >= job.world.getMaxHeight()) {
            job.position++;
            return 0;
        }
        Chunk chunk = job.world.getChunkAt(sx, sz);
        if (job.ticket != chunk) {
            release(job);
            chunk.addPluginChunkTicket(plugin);
            job.ticket = chunk;
        }
        int changed = 0;
        while (job.cell < 4096) {
            int cell = job.cell++;
            int x = sx << 4 | cell & 15;
            int y = sy << 4 | cell >> 8;
            int z = sz << 4 | cell >> 4 & 15;
            int id = section == null ? 0 : section[cell];
            if (id == 0 && !job.clearAir || !v.contains(x, y, z)) {
                continue;
            }
            Block block = chunk.getBlock(cell & 15, y, cell >> 4 & 15);
            BlockData wanted = job.map.data(id);
            if (id == 0 ? !block.isEmpty() : !block.getBlockData().equals(wanted)) {
                if (block.getState(false) instanceof org.bukkit.inventory.BlockInventoryHolder holder) {
                    holder.getInventory().clear();
                }
                block.setBlockData(wanted, false);
                job.changed++;
                if (++changed >= budget) {
                    break;
                }
            }
            if ((cell & 255) == 0 && System.nanoTime() > deadline) {
                break;
            }
        }
        if (job.cell >= 4096) {
            job.cell = 0;
            job.position++;
        }
        return changed;
    }


    public void shutdown() {
        queue.forEach(job -> {
            release(job);
            job.done.complete(false);
        });
        queue.clear();
    }
}
