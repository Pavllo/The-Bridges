package com.mineplexbridges.abilities;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.AbilityDefinition;
import com.mineplexbridges.config.AbilityDefinition.Trigger;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.platform.ItemComponentAdapter;
import com.mineplexbridges.platform.MaterialResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Finds the ability behind a click or event, checks phase, region, cost and cooldown on the server, and runs it.
 * One shared timer handles passive abilities and the "ready" notices of all players.
 */
public final class AbilityManager {

    private static final NamespacedKey DAMAGE = new NamespacedKey("mineplexbridges", "projectile-damage");

    private final ConfigManager config;
    private final ArenaManager arenas;
    private final KitManager kits;
    private final Abilities abilities;
    private final GadgetManager gadgets;
    private final Effects effects;
    private final MessageService messages;
    private final ItemComponentAdapter items;
    private final MaterialResolver materials;
    private final CooldownManager cooldowns = new CooldownManager(System::currentTimeMillis);
    private final Map<CooldownManager.Key, Integer> usedCharges = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private int second;

    public AbilityManager(ConfigManager config, ArenaManager arenas, KitManager kits, Abilities abilities, GadgetManager gadgets, Effects effects,
                          MessageService messages, ItemComponentAdapter items, MaterialResolver materials) {
        this.config = config;
        this.arenas = arenas;
        this.kits = kits;
        this.abilities = abilities;
        this.gadgets = gadgets;
        this.effects = effects;
        this.messages = messages;
        this.items = items;
        this.materials = materials;
    }

    public void validate(Logger logger) {
        config.get().abilities().values().stream().filter(a -> !abilities.isKnown(a.type))
                .forEach(a -> logger.warning("Configuration: abilities.yml > " + a.id + ": unknown type '" + a.type + "'"));
    }

    static String phase(GameState state) {
        return state == GameState.PRE_GAME ? "preparation" : state == GameState.BRIDGES_ACTIVATING ? "bridges" : state.isCombat() ? "combat" : "";
    }

    static void projectileDamage(Entity projectile, double damage) {
        projectile.getPersistentDataContainer().set(DAMAGE, PersistentDataType.DOUBLE, damage);
    }

    /** Fixed damage of an ability projectile, or null for ordinary ones. */
    public static Double projectileDamage(Entity projectile) {
        return projectile.getPersistentDataContainer().get(DAMAGE, PersistentDataType.DOUBLE);
    }

    private boolean matches(AbilityDefinition ability, ItemStack item) {
        if (ability.givesItem) {
            String tag = items.tag(item, KitManager.ABILITY_TAG);
            return tag != null && List.of(tag.split(",")).contains(ability.id);
        }
        if (item == null || item.isEmpty()) {
            return false;
        }
        return ability.item.startsWith("*") ? item.getType().name().endsWith(ability.item.substring(1)) : item.getType() == materials.find(ability.item);
    }

    /** Handles a click. Returns true when an ability of the held item consumed it. */
    public boolean click(Player player, EquipmentSlot hand, Trigger trigger) {
        Participant participant = arenas.fighter(player);
        if (participant == null) {
            return false;
        }
        ItemStack item = player.getInventory().getItem(hand);
        List<AbilityDefinition> matching = kits.abilities(participant.kit).stream().filter(a -> a.trigger.isActive() && matches(a, item)).toList();
        Trigger wanted = trigger == Trigger.RIGHT_CLICK && player.isSneaking() && matching.stream().anyMatch(a -> a.trigger == Trigger.SNEAK_RIGHT_CLICK)
                ? Trigger.SNEAK_RIGHT_CLICK : trigger;
        for (AbilityDefinition ability : matching) {
            if (ability.trigger != wanted) {
                continue;
            }
            long now = System.currentTimeMillis();
            Long last = lastClick.put(player.getUniqueId(), now);
            if (last == null || now - last > 150) {
                activate(player, participant, ability, null, true);
            }
            return true;
        }
        return false;
    }

    /** Runs abilities bound to something that happened to the player. */
    public void fire(Player player, Trigger trigger, Player target) {
        Participant participant = arenas.fighter(player);
        if (participant != null) {
            for (AbilityDefinition ability : kits.abilities(participant.kit)) {
                if (ability.trigger == trigger) {
                    activate(player, participant, ability, target, false);
                }
            }
        }
    }

    private boolean activate(Player player, Participant participant, AbilityDefinition ability, Player target, boolean feedback) {
        ArenaInstance arena = arenas.of(player);
        Text name = Text.of("ability." + ability.id + ".name");
        if (!ability.states.contains(phase(arena.state()))) {
            if (feedback) {
                messages.actionBar(player, "ability.wrong-phase", "ability", name);
            }
            return false;
        }
        long left = cooldowns.remaining(player.getUniqueId(), ability.id);
        if (left > 0) {
            if (feedback) {
                messages.actionBar(player, "ability.cooldown", "ability", name, "seconds", CooldownManager.seconds(left));
            }
            return false;
        }
        Material cost = ability.costAmount > 0 ? materials.find(ability.costMaterial) : null;
        if (cost != null && !player.getInventory().containsAtLeast(new ItemStack(cost), ability.costAmount)) {
            if (feedback) {
                messages.actionBar(player, "ability.no-resources", "ability", name);
            }
            return false;
        }
        Ability action = abilities.get(ability.type);
        if (action == null || !action.use(new AbilityContext(player, participant, arena, ability, target))) {
            return false;
        }
        if (cost != null) {
            player.getInventory().removeItem(new ItemStack(cost, ability.costAmount));
        }
        effects.particles(player.getLocation().add(0, 1, 0), ability.particle, 20, 0.5, 0.05);
        effects.soundAt(player.getLocation(), ability.sound, 0.9f, 1);
        CooldownManager.Key key = new CooldownManager.Key(player.getUniqueId(), ability.id);
        int used = usedCharges.merge(key, 1, Integer::sum);
        if (used >= ability.charges && ability.cooldown > 0) {
            usedCharges.remove(key);
            cooldowns.tryUse(player.getUniqueId(), ability.id, (long) (ability.cooldown * 1000));
            if (ability.givesItem) {
                items.showCooldown(player, "ability_" + first(participant, ability), (int) (ability.cooldown * 20));
            }
        }
        return true;
    }

    /** The cooldown group belongs to the first ability on a shared item. */
    private String first(Participant participant, AbilityDefinition ability) {
        return kits.abilities(participant.kit).stream().filter(a -> a.givesItem && a.item.equals(ability.item)).findFirst().orElse(ability).id;
    }

    /** Called once a second. */
    public void tick() {
        second++;
        for (CooldownManager.Key ready : cooldowns.drainReady()) {
            AbilityDefinition ability = config.get().abilities().get(ready.ability());
            Player player = Bukkit.getPlayer(ready.player());
            if (player != null && ability != null && ability.trigger.isActive() && ability.cooldown >= 5 && arenas.fighter(player) != null) {
                messages.actionBar(player, "ability.ready", "ability", Text.of("ability." + ability.id + ".name"));
                effects.sound(player, "block.note_block.pling", 0.5f, 1.6f);
            }
        }
        for (ArenaInstance arena : arenas.all()) {
            if (!arena.state().isPlaying()) {
                continue;
            }
            for (Participant participant : arena.alive()) {
                Player player = participant.player();
                if (player == null) {
                    continue;
                }
                for (AbilityDefinition ability : kits.abilities(participant.kit)) {
                    if (ability.trigger == Trigger.PASSIVE && second % ability.interval == 0) {
                        activate(player, participant, ability, null, false);
                    }
                }
            }
        }
    }

    /** Abilities that act once whenever the player spawns on the island. */
    public void spawned(Player player, Participant participant) {
        for (AbilityDefinition ability : kits.abilities(participant.kit)) {
            if (ability.trigger == Trigger.START || ability.trigger == Trigger.PASSIVE && ability.type.equals("attribute")) {
                activate(player, participant, ability, null, false);
            }
        }
    }

    /** Sum of a number from all active damage_modifier abilities, starting at the neutral value. */
    public double modifier(Player player, String name, double neutral) {
        Participant participant = arenas.fighter(player);
        if (participant == null) {
            return neutral;
        }
        double value = neutral;
        String phase = phase(arenas.of(player).state());
        for (AbilityDefinition ability : kits.abilities(participant.kit)) {
            if (!ability.type.equals("damage_modifier") || !ability.states.contains(phase)) {
                continue;
            }
            String weapon = ability.params.getString("weapon", "");
            if (name.equals("dealt-bonus") && !weapon.isBlank() && !player.getInventory().getItemInMainHand().getType().name().endsWith(weapon)) {
                continue;
            }
            value = neutral == 1 ? value * ability.params.getDouble(name, 1) : value + ability.params.getDouble(name, 0);
        }
        return value;
    }

    public boolean smelts(Participant participant, ArenaInstance arena) {
        return kits.abilities(participant.kit).stream().anyMatch(a -> a.type.equals("auto_smelt") && a.states.contains(phase(arena.state())));
    }

    /** After death, elimination or leaving. */
    public void clear(UUID player) {
        cooldowns.clear(player);
        usedCharges.keySet().removeIf(key -> key.player().equals(player));
        lastClick.remove(player);
        gadgets.clear(player);
    }

    public int activeCooldowns() {
        return cooldowns.size();
    }
}
