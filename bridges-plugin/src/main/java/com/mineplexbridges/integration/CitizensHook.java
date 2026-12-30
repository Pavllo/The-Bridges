package com.mineplexbridges.integration;

import com.mineplexbridges.lobby.NpcProvider;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.MemoryNPCDataStore;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.Equipment;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

/** Lobby figures as Citizens NPCs. They live in memory only and never touch the NPCs saved by the administrator. */
public final class CitizensHook implements NpcProvider {

    private final NPCRegistry registry = CitizensAPI.createAnonymousNPCRegistry(new MemoryNPCDataStore());

    @Override
    public Entity spawn(Location at, String name, ItemStack helmet, ItemStack hand) {
        NPC npc = registry.createNPC(EntityType.PLAYER, name);
        npc.setProtected(true);
        npc.data().set(NPC.Metadata.NAMEPLATE_VISIBLE, false);
        npc.data().set(NPC.Metadata.SHOULD_SAVE, false);
        Equipment equipment = npc.getOrAddTrait(Equipment.class);
        equipment.set(Equipment.EquipmentSlot.HELMET, helmet);
        equipment.set(Equipment.EquipmentSlot.HAND, hand);
        if (!npc.spawn(at)) {
            npc.destroy();
            throw new IllegalStateException("Citizens refused to spawn " + name);
        }
        return npc.getEntity();
    }

    @Override
    public void remove(Entity entity) {
        NPC npc = registry.getNPC(entity);
        if (npc != null) {
            npc.destroy();
        } else {
            entity.remove();
        }
    }
}
