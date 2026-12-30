package com.mineplexbridges.player;

import com.mineplexbridges.platform.AttributeResolver;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * What a player carried when they disconnected. Taking it empties the player at the same moment, so the items exist
 * either here or on the player and can never be duplicated.
 */
public record SavedState(Location location, ItemStack[] contents, int slot, double health, int food, float saturation, float exp, int level, int fireTicks) {

    public static SavedState take(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            contents[i] = contents[i] == null ? null : contents[i].clone();
        }
        SavedState state = new SavedState(player.getLocation(), contents, player.getInventory().getHeldItemSlot(), player.getHealth(), player.getFoodLevel(),
                player.getSaturation(), player.getExp(), player.getLevel(), player.getFireTicks());
        player.getInventory().clear();
        return state;
    }

    public void restore(Player player) {
        player.getInventory().setContents(contents);
        player.getInventory().setHeldItemSlot(slot);
        player.setHealth(Math.max(1, Math.min(health, 20)));
        player.setFoodLevel(food);
        player.setSaturation(saturation);
        player.setExp(exp);
        player.setLevel(level);
        player.setFireTicks(fireTicks);
    }

    /** Brings a player to a clean state between lobby, match and spectating. */
    public static void reset(Player player, GameMode mode, AttributeResolver attributes) {
        player.closeInventory();
        player.setItemOnCursor(null);
        player.getInventory().clear();
        player.leaveVehicle();
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        attributes.clear(player);
        player.setGameMode(mode);
        player.setAllowFlight(mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR);
        player.setFlying(false);
        player.setInvisible(false);
        player.setCollidable(true);
        player.setGlowing(false);
        player.setHealth(attributes.maxHealth(player));
        player.setAbsorptionAmount(0);
        player.setFoodLevel(20);
        player.setSaturation(5);
        player.setExhaustion(0);
        player.setExp(0);
        player.setLevel(0);
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        player.setFallDistance(0);
        player.setArrowsInBody(0);
        player.setVelocity(new org.bukkit.util.Vector());
        player.setWorldBorder(null);
        player.setWalkSpeed(0.2f);
    }
}
