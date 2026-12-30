package com.mineplexbridges.mining;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ore rules: statistics, fortune, automatic smelting, regeneration, and no profit from ore that players placed. */
public final class MiningManager {

    private record Regrowth(UUID match, Location at, BlockData data, long when) { }

    private static final Map<Material, Material> SMELTED = Map.of(Material.RAW_IRON, Material.IRON_INGOT, Material.RAW_GOLD, Material.GOLD_INGOT,
            Material.RAW_COPPER, Material.COPPER_INGOT, Material.IRON_ORE, Material.IRON_INGOT, Material.DEEPSLATE_IRON_ORE, Material.IRON_INGOT,
            Material.GOLD_ORE, Material.GOLD_INGOT, Material.DEEPSLATE_GOLD_ORE, Material.GOLD_INGOT, Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP);

    private final Map<ArenaInstance, List<Regrowth>> regrowth = new HashMap<>();

    public static boolean isOre(Material material) {
        return material == Material.ANCIENT_DEBRIS || material == Material.NETHER_QUARTZ_ORE || material == Material.NETHER_GOLD_ORE
                || Tag.COAL_ORES.isTagged(material) || Tag.IRON_ORES.isTagged(material) || Tag.GOLD_ORES.isTagged(material) || Tag.COPPER_ORES.isTagged(material)
                || Tag.REDSTONE_ORES.isTagged(material) || Tag.LAPIS_ORES.isTagged(material) || Tag.DIAMOND_ORES.isTagged(material) || Tag.EMERALD_ORES.isTagged(material);
    }

    /**
     * Records a broken block and returns the drops that replace the normal ones, or null to leave them alone.
     *
     * @param smelt whether an ability smelts for this player
     */
    public Collection<ItemStack> mined(ArenaInstance arena, Participant participant, Block block, ItemStack tool, boolean smelt) {
        long key = ArenaInstance.key(block);
        boolean own = arena.placed.remove(key);
        if (!own) {
            participant.add(Stat.BLOCKS_MINED, 1);
        }
        if (!isOre(block.getType())) {
            return null;
        }
        if (own) {
            // A placed ore gives back exactly itself, so silk touch and fortune cannot be combined for profit.
            return block.getDrops(tool).isEmpty() ? List.of() : List.of(new ItemStack(block.getType()));
        }
        participant.add(Stat.ORES_MINED, 1);
        if (arena.rules().oreRegeneration > 0) {
            regrowth.computeIfAbsent(arena, k -> new ArrayList<>()).add(new Regrowth(arena.matchId, block.getLocation(), block.getBlockData(),
                    System.currentTimeMillis() + arena.rules().oreRegeneration * 1000L));
        }
        ItemStack used = tool;
        if (!arena.rules().fortune && tool.containsEnchantment(Enchantment.FORTUNE)) {
            used = tool.clone();
            used.removeEnchantment(Enchantment.FORTUNE);
        } else if (!smelt && !arena.rules().autoSmelt) {
            return null;
        }
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack drop : block.getDrops(used)) {
            Material smelted = smelt || arena.rules().autoSmelt ? SMELTED.get(drop.getType()) : null;
            drops.add(smelted == null ? drop : new ItemStack(smelted, drop.getAmount()));
        }
        return drops;
    }

    public void tick(ArenaInstance arena) {
        List<Regrowth> list = regrowth.get(arena);
        if (list == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Iterator<Regrowth> it = list.iterator(); it.hasNext();) {
            Regrowth ore = it.next();
            if (!ore.match().equals(arena.matchId)) {
                it.remove();
            } else if (ore.when() <= now) {
                Block block = ore.at().getBlock();
                if (block.isEmpty() && ore.at().getWorld().getNearbyEntities(ore.at().clone().add(0.5, 0.5, 0.5), 0.6, 1, 0.6).isEmpty()) {
                    block.setBlockData(ore.data(), false);
                }
                it.remove();
            }
        }
    }

    public void clear(ArenaInstance arena) {
        regrowth.remove(arena);
    }
}
