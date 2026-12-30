package com.mineplexbridges.integration;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Reads the selection of an administrator. FastAsyncWorldEdit provides the same classes. */
public final class WorldEditHook {

    private WorldEditHook() {
    }

    /** Checks that the classes are really there. */
    public static void connect() {
        WorldEdit.getInstance().getSessionManager();
    }

    /** Both corners, or null when nothing is selected. */
    public static Location[] selection(Player player) {
        try {
            var actor = BukkitAdapter.adapt(player);
            Region region = WorldEdit.getInstance().getSessionManager().get(actor).getSelection(actor.getWorld());
            BlockVector3 min = region.getMinimumPoint();
            BlockVector3 max = region.getMaximumPoint();
            return new Location[] {new Location(player.getWorld(), min.x(), min.y(), min.z()), new Location(player.getWorld(), max.x(), max.y(), max.z())};
        } catch (IncompleteRegionException e) {
            return null;
        }
    }
}
