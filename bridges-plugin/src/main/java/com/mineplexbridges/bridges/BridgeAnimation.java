package com.mineplexbridges.bridges;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.arena.Stage;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.generator.BridgePlan;
import com.mineplexbridges.platform.BlockPalette;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Builds all bridges of one arena. Driven by the single shared timer in {@link BridgeManager}. */
final class BridgeAnimation {

    private record Placement(BridgePlan.Placed block, boolean warning) { }

    private static final class Track {
        final BridgePlan plan;
        final BridgeTimeline warnings;
        final BridgeTimeline build;

        Track(BridgePlan plan, BridgePattern pattern, int warningTicks, int buildTicks, long seed) {
            this.plan = plan;
            this.warnings = new BridgeTimeline(pattern, plan.slices().size(), warningTicks, seed);
            this.build = new BridgeTimeline(pattern, plan.slices().size(), buildTicks, seed);
        }
    }

    private final ArenaInstance arena;
    private final UUID match;
    private final Stage stage;
    private final BlockPalette palette;
    private final Effects effects;
    private final BlockData warningBlock = Material.YELLOW_STAINED_GLASS.createBlockData();
    private final List<Track> tracks = new ArrayList<>();
    private final Deque<Placement> pending = new ArrayDeque<>();
    private final int warningTicks;
    private final int buildTicks;
    private final Runnable finished;
    private int tick;

    BridgeAnimation(ArenaInstance arena, BlockPalette palette, Effects effects, Runnable finished) {
        this.arena = arena;
        this.match = arena.matchId;
        this.stage = arena.stage();
        this.palette = palette;
        this.effects = effects;
        this.finished = finished;
        this.warningTicks = arena.rules().bridgesAnimated ? arena.rules().bridgeWarning * 20 : 0;
        this.buildTicks = arena.rules().bridgesAnimated ? arena.rules().bridgeAnimation * 20 : 1;
        int index = 0;
        for (BridgePlan plan : stage.map().map().bridges()) {
            tracks.add(new Track(plan, arena.rules().bridgePattern, Math.max(1, warningTicks), buildTicks, arena.meta().seed + index++));
        }
    }

    ArenaInstance arena() {
        return arena;
    }

    double progress() {
        return tracks.stream().mapToDouble(t -> t.build.progress()).average().orElse(1);
    }

    /** Returns true when the animation is over, either finished or abandoned because the match ended. */
    boolean run(int budget) {
        if (!arena.matchId.equals(match) || arena.stage() != stage || !arena.state().isPlaying()) {
            return true;
        }
        if (tick < warningTicks) {
            for (Track track : tracks) {
                track.warnings.due(tick).forEach(slice -> queue(track, slice, true));
            }
        } else {
            for (Track track : tracks) {
                track.build.due(tick - warningTicks).forEach(slice -> queue(track, slice, false));
            }
        }
        place(budget);
        tick++;
        if (pending.isEmpty() && tick >= warningTicks && tracks.stream().allMatch(t -> t.build.finished())) {
            finished.run();
            return true;
        }
        return false;
    }

    private void queue(Track track, int slice, boolean warning) {
        List<BridgePlan.Placed> blocks = track.plan.slices().get(slice);
        if (blocks.isEmpty()) {
            return;
        }
        for (BridgePlan.Placed block : blocks) {
            pending.add(new Placement(block, warning));
        }
        BridgePlan.Placed first = blocks.get(blocks.size() / 2);
        Location at = new Location(stage.world(), first.x() + 0.5, first.y() + 1.2, first.z() + 0.5);
        if (arena.rules().bridgeParticles) {
            effects.particles(at, warning ? "wax_on" : "cloud", warning ? 6 : 8, 1.2, 0.02);
        }
        if (arena.rules().bridgeSounds && slice % (warning ? 4 : 2) == 0) {
            effects.soundAt(at, warning ? "block.note_block.hat" : "block.piston.extend", 0.7f, warning ? 1.4f : 0.8f + slice % 5 * 0.08f);
        }
    }

    private void place(int budget) {
        World world = stage.world();
        Set<Long> solid = new HashSet<>();
        for (int i = 0; i < budget && !pending.isEmpty(); i++) {
            Placement next = pending.poll();
            BridgePlan.Placed p = next.block();
            Block block = world.getBlockAt(p.x(), p.y(), p.z());
            long key = ArenaInstance.key(p.x(), p.y(), p.z());
            if (next.warning()) {
                if (block.isEmpty()) {
                    block.setBlockData(warningBlock, false);
                    solid.add(key);
                }
                continue;
            }
            if (block.getState(false) instanceof org.bukkit.inventory.BlockInventoryHolder holder) {
                holder.getInventory().forEach(item -> {
                    if (item != null) {
                        world.dropItemNaturally(block.getLocation().add(0.5, 1, 0.5), item);
                    }
                });
                holder.getInventory().clear();
            }
            block.setBlockData(palette.resolve(p.state().toString()), false);
            arena.placed.remove(key);
            arena.bridgeBlocks.add(key);
            solid.add(key);
        }
        if (!solid.isEmpty()) {
            freePlayers(solid);
        }
    }

    /** Lifts anyone standing where a block has just appeared, so nobody is trapped or suffocates. */
    private void freePlayers(Set<Long> solid) {
        for (Participant participant : arena.alive()) {
            Player player = participant.player();
            if (player == null) {
                continue;
            }
            Location at = player.getLocation();
            int x = at.getBlockX();
            int z = at.getBlockZ();
            if (!solid.contains(ArenaInstance.key(x, at.getBlockY(), z)) && !solid.contains(ArenaInstance.key(x, at.getBlockY() + 1, z))) {
                continue;
            }
            for (int up = 1; up <= 12; up++) {
                Block feet = stage.world().getBlockAt(x, at.getBlockY() + up, z);
                if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable()) {
                    Location free = feet.getLocation().add(0.5, 0, 0.5);
                    free.setYaw(at.getYaw());
                    free.setPitch(at.getPitch());
                    player.setFallDistance(0);
                    player.teleport(free);
                    break;
                }
            }
        }
    }
}
