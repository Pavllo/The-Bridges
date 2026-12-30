package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockVolume;

import java.util.List;

/** A generated arena: the playable world without bridges, the bridge plans, and gameplay metadata. */
public record ArenaMap(MapMetadata metadata, BlockVolume blocks, List<BridgePlan> bridges, List<int[]> checkpoints, long generationMillis) {

    /** The WITH_BRIDGES variant, for previews and administration. */
    public BlockVolume withBridges() {
        BlockVolume copy = blocks.copy();
        for (BridgePlan bridge : bridges) {
            for (List<BridgePlan.Placed> slice : bridge.slices()) {
                for (BridgePlan.Placed placed : slice) {
                    copy.set(placed.x(), placed.y(), placed.z(), copy.palette().id(placed.state()));
                }
            }
        }
        return copy;
    }
}
