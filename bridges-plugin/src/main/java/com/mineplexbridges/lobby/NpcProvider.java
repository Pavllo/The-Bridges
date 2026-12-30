package com.mineplexbridges.lobby;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.ItemStack;

/** Creates the figures in the lobby. Implemented with vanilla entities and, when installed, with Citizens. */
public interface NpcProvider {

    Entity spawn(Location at, String name, ItemStack helmet, ItemStack hand);

    void remove(Entity entity);
}
