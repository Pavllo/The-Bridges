package com.mineplexbridges.lobby;

import com.mineplexbridges.config.ConfigManager;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

/** Ordinary entities without artificial intelligence. */
public final class VanillaNpcProvider implements NpcProvider {

    private final ConfigManager config;

    public VanillaNpcProvider(ConfigManager config) {
        this.config = config;
    }

    @Override
    public Entity spawn(Location at, String name, ItemStack helmet, ItemStack hand) {
        NamespacedKey key = NamespacedKey.fromString(config.get().lobby().getString("npcs.entity", "MANNEQUIN").toLowerCase(Locale.ROOT));
        EntityType type = key == null ? null : Registry.ENTITY_TYPE.get(key);
        if (type == null || type.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(type.getEntityClass()) || !type.isSpawnable()) {
            type = EntityType.MANNEQUIN;
        }
        LivingEntity entity = (LivingEntity) at.getWorld().spawnEntity(at, type);
        entity.setPersistent(false);
        entity.setRemoveWhenFarAway(false);
        entity.setInvulnerable(true);
        entity.setAI(false);
        entity.setGravity(false);
        entity.setSilent(true);
        entity.setCollidable(false);
        entity.setCustomNameVisible(false);
        if (entity instanceof Mannequin mannequin) {
            mannequin.setImmovable(true);
            mannequin.setDescription(null);
        }
        if (entity.getEquipment() != null) {
            entity.getEquipment().setHelmet(helmet);
            entity.getEquipment().setItemInMainHand(hand);
        }
        return entity;
    }

    @Override
    public void remove(Entity entity) {
        entity.remove();
    }
}
