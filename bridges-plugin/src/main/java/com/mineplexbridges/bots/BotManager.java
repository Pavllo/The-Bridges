package com.mineplexbridges.bots;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.combat.CombatManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.hazards.HazardManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.statistics.Stat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Simple computer opponents for trying out a match. They wander on their island, walk over the bridges and hit the
 * nearest enemy. A match with bots is always a test: it stores no statistics and pays no rewards.
 */
public final class BotManager implements Listener {

    /** How well a bot fights. */
    public enum Level {
        EASY(0.55, 26, Material.WOODEN_SWORD, false), NORMAL(0.8, 16, Material.STONE_SWORD, true);

        final double accuracy;
        final int attackTicks;
        final Material weapon;
        final boolean heals;

        Level(double accuracy, int attackTicks, Material weapon, boolean heals) {
            this.accuracy = accuracy;
            this.attackTicks = attackTicks;
            this.weapon = weapon;
            this.heals = heals;
        }
    }

    private static final class Bot {
        final ArenaInstance arena;
        final Participant participant;
        final Level level;
        Zombie body;
        Location last;
        Location walk;
        int ready;
        int stuck;
        int lastHurt;

        Bot(ArenaInstance arena, Participant participant, Level level) {
            this.arena = arena;
            this.participant = participant;
            this.level = level;
        }
    }

    private record Side(ArenaInstance arena, Participant participant) { }

    private static final int PERIOD = 4;
    private static final double REACH = 2.9;
    private static final double SIGHT = 24;
    private static final int ABANDONED_SECONDS = 60;

    private final Plugin plugin;
    private final ArenaManager arenas;
    private final GameManager games;
    private final MessageService messages;
    private final Map<UUID, Bot> bots = new HashMap<>();
    private final Map<UUID, Bot> bodies = new HashMap<>();
    private final Map<World, Set<Long>> tickets = new HashMap<>();
    private final Map<ArenaInstance, Integer> abandoned = new HashMap<>();
    private final Random random = new Random();
    private int now;

    public BotManager(Plugin plugin, ArenaManager arenas, GameManager games, MessageService messages) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.games = games;
        this.messages = messages;
    }

    // ---------------------------------------------------------------- adding and removing

    /** Adds up to this many bots to a waiting arena and returns how many fitted. */
    public int add(ArenaInstance arena, int amount, Level level) {
        if (!arena.isJoinable() || arena.stage().world().getDifficulty() == Difficulty.PEACEFUL) {
            return 0;
        }
        int count = Math.min(amount, arena.rules().maximumPlayers() - arena.participants().size());
        int number = 0;
        for (int i = 0; i < count; i++) {
            String name;
            do {
                name = "Bot" + ++number;
            } while (isTaken(arena, name));
            Participant participant = new Participant(UUID.randomUUID(), name, true);
            arena.participantMap().put(participant.id, participant);
            bots.put(participant.id, new Bot(arena, participant, level));
        }
        return count;
    }

    private static boolean isTaken(ArenaInstance arena, String name) {
        return arena.participants().stream().anyMatch(p -> p.name.equals(name));
    }

    /** Only before the start; later they would count as eliminated. */
    public int remove(ArenaInstance arena, int amount) {
        if (!arena.state().isJoinable()) {
            return 0;
        }
        List<Participant> list = arena.participants().stream().filter(p -> p.bot).limit(amount).toList();
        for (Participant participant : list) {
            arena.participantMap().remove(participant.id);
            bots.remove(participant.id);
        }
        return list.size();
    }

    /** Called by every reset, before the match data is cleared. */
    public void clear(ArenaInstance arena) {
        for (Bot bot : List.copyOf(bots.values())) {
            if (bot.arena == arena) {
                removeBody(bot);
                bots.remove(bot.participant.id);
            }
        }
        abandoned.remove(arena);
    }

    public void shutdown() {
        List.copyOf(bots.values()).forEach(this::removeBody);
        bots.clear();
        tickets.forEach((world, keys) -> keys.forEach(key -> world.removePluginChunkTicket((int) (key >> 32), key.intValue(), plugin)));
        tickets.clear();
    }

    /** The mob a bot is playing with, or null while it has none. */
    public LivingEntity body(Participant participant) {
        Bot bot = bots.get(participant.id);
        return bot == null ? null : bot.body;
    }

    private void removeBody(Bot bot) {
        if (bot.body != null) {
            bodies.remove(bot.body.getUniqueId());
            bot.body.remove();
            bot.body = null;
        }
    }

    // ---------------------------------------------------------------- the body

    public void spawn(ArenaInstance arena, Participant participant) {
        Bot bot = bots.get(participant.id);
        if (bot != null) {
            Location at = arena.spawn(participant);
            participant.lastSafe = at;
            participant.protectedUntil = System.currentTimeMillis() + arena.rules().protection * 1000L;
            spawn(bot, at, 20);
        }
    }

    private void spawn(Bot bot, Location at, double health) {
        removeBody(bot);
        at.getChunk();
        int rgb = bot.arena.team(bot.participant).color.rgb();
        Zombie body = at.getWorld().spawn(at, Zombie.class);
        body.setAdult();
        Entity seat = body.getVehicle();
        if (seat != null) {
            body.leaveVehicle();
            seat.remove();
        }
        body.setPersistent(false);
        body.setRemoveWhenFarAway(false);
        body.setCanPickupItems(false);
        body.setCanBreakDoors(false);
        body.setShouldBurnInDay(false);
        body.setSilent(true);
        body.customName(Component.text(bot.participant.name, TextColor.color(rgb)));
        body.setCustomNameVisible(true);
        Bukkit.getMobGoals().removeAllGoals(body);
        base(body, Attribute.MAX_HEALTH, 20);
        base(body, Attribute.ARMOR, 0);
        base(body, Attribute.ATTACK_DAMAGE, 1);
        base(body, Attribute.MOVEMENT_SPEED, 0.23);
        base(body, Attribute.FOLLOW_RANGE, 40);
        base(body, Attribute.KNOCKBACK_RESISTANCE, 0);
        base(body, Attribute.SPAWN_REINFORCEMENTS, 0);
        body.setHealth(Math.min(20, Math.max(1, health)));
        dress(body, Color.fromRGB(rgb), bot.level);
        bot.body = body;
        bot.last = at;
        bot.walk = null;
        bodies.put(body.getUniqueId(), bot);
    }

    private static void base(LivingEntity body, Attribute attribute, double value) {
        AttributeInstance instance = body.getAttribute(attribute);
        if (instance != null) {
            List.copyOf(instance.getModifiers()).forEach(instance::removeModifier);
            instance.setBaseValue(value);
        }
    }

    private static void dress(Zombie body, Color color, Level level) {
        EntityEquipment wear = body.getEquipment();
        wear.clear();
        wear.setHelmet(new ItemStack(Material.PLAYER_HEAD));
        wear.setChestplate(dyed(Material.LEATHER_CHESTPLATE, color));
        wear.setLeggings(dyed(Material.LEATHER_LEGGINGS, color));
        wear.setBoots(dyed(Material.LEATHER_BOOTS, color));
        wear.setItemInMainHand(new ItemStack(level.weapon));
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND)) {
            wear.setDropChance(slot, 0);
        }
    }

    private static ItemStack dyed(Material material, Color color) {
        ItemStack item = new ItemStack(material);
        item.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(color));
        return item;
    }

    // ---------------------------------------------------------------- behaviour

    /** Every {@value #PERIOD} ticks. */
    public void tick() {
        if (bots.isEmpty() && tickets.isEmpty()) {
            return;
        }
        now += PERIOD;
        if (now % 20 == 0) {
            abandoned();
        }
        Map<World, Set<Long>> wanted = new HashMap<>();
        for (Bot bot : List.copyOf(bots.values())) {
            if (bot.arena.state().isPlaying() && bot.participant.isAlive() && bot.body != null) {
                act(bot);
                if (bot.body != null) {
                    int x = bot.body.getLocation().getBlockX() >> 4;
                    int z = bot.body.getLocation().getBlockZ() >> 4;
                    Set<Long> keys = wanted.computeIfAbsent(bot.body.getWorld(), w -> new HashSet<>());
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            keys.add((long) (x + dx) << 32 | (z + dz) & 0xFFFFFFFFL);
                        }
                    }
                }
            }
        }
        holdChunks(wanted);
    }

    /** Bots far away from every player still need loaded ground. */
    private void holdChunks(Map<World, Set<Long>> wanted) {
        tickets.forEach((world, keys) -> {
            if (Bukkit.getWorld(world.getUID()) != null) {
                Set<Long> keep = wanted.getOrDefault(world, Set.of());
                keys.stream().filter(key -> !keep.contains(key)).forEach(key -> world.removePluginChunkTicket((int) (key >> 32), key.intValue(), plugin));
            }
        });
        wanted.forEach((world, keys) -> {
            Set<Long> held = tickets.getOrDefault(world, Set.of());
            keys.stream().filter(key -> !held.contains(key)).forEach(key -> world.addPluginChunkTicket((int) (key >> 32), key.intValue(), plugin));
        });
        tickets.clear();
        tickets.putAll(wanted);
    }

    /** Bots do not keep an arena busy once every person has left. */
    private void abandoned() {
        for (ArenaInstance arena : List.copyOf(new HashSet<>(bots.values().stream().map(b -> b.arena).toList()))) {
            boolean people = !arena.audience().isEmpty() || arena.participants().stream().anyMatch(p -> !p.bot && p.isAlive());
            if (people) {
                abandoned.remove(arena);
            } else if (abandoned.merge(arena, 1, Integer::sum) >= ABANDONED_SECONDS) {
                abandoned.remove(arena);
                if (arena.state().isJoinable()) {
                    remove(arena, Integer.MAX_VALUE);
                } else {
                    games.reset(arena);
                }
            }
        }
    }

    private void act(Bot bot) {
        Zombie body = bot.body;
        ArenaInstance arena = bot.arena;
        if (body.isDead()) {
            return;
        }
        if (!body.isValid()) {
            // Its chunk was unloaded or another plugin removed it.
            spawn(bot, arena.mayStand(bot.participant.team, bot.last) ? bot.last : arena.spawn(bot.participant), body.getHealth());
            return;
        }
        Location at = body.getLocation();
        if (at.getY() < arena.meta().voidY) {
            body.damage(10_000, DamageSource.builder(DamageType.OUT_OF_WORLD).build());
            return;
        }
        if (!arena.mayStand(bot.participant.team, at)) {
            body.teleport(arena.spawn(bot.participant));
            return;
        }
        if (now % 20 == 0 && hurtByPlace(bot, at)) {
            return;
        }
        if (bot.level.heals && now % 80 == 0 && now - bot.lastHurt > 100) {
            body.setHealth(Math.min(20, body.getHealth() + 1));
        }
        LivingEntity enemy = arena.state().isCombat() ? enemy(bot, at) : null;
        if (enemy != null) {
            double distance = at.distance(enemy.getLocation());
            if (distance < 6) {
                body.lookAt(enemy);
            }
            if (distance <= REACH && now >= bot.ready && body.hasLineOfSight(enemy)) {
                bot.ready = now + bot.level.attackTicks + random.nextInt(8);
                body.swingMainHand();
                if (random.nextDouble() < bot.level.accuracy) {
                    body.attack(enemy);
                }
                return;
            }
        }
        if ((now + bot.participant.name.hashCode() * PERIOD) % 20 == 0) {
            move(bot, at, enemy);
        }
    }

    /** Water and the shrinking border. Returns true when it was fatal. */
    private boolean hurtByPlace(Bot bot, Location at) {
        ArenaInstance arena = bot.arena;
        Ruleset rules = arena.rules();
        double water = arena.regionsOpen ? rules.waterDamageLater : rules.waterDamage;
        if (water > 0 && bot.body.isInWater() && at.getY() <= arena.meta().waterY + 1 && !arena.isSafeWater(at.getBlockX(), at.getBlockY(), at.getBlockZ())) {
            bot.body.damage(water, DamageSource.builder(DamageType.DROWN).build());
        } else if (arena.borderRadius > 0 && Math.max(Math.abs(at.getX() - HazardManager.centerX(arena)), Math.abs(at.getZ() - HazardManager.centerZ(arena))) > arena.borderRadius) {
            bot.body.damage(rules.border.damage(), DamageSource.builder(DamageType.OUTSIDE_BORDER).build());
        }
        return bot.body == null || bot.body.isDead();
    }

    private void move(Bot bot, Location at, LivingEntity enemy) {
        ArenaInstance arena = bot.arena;
        boolean moved = bot.last == null || bot.last.getWorld() != at.getWorld() || bot.last.distanceSquared(at) > 0.6;
        bot.last = at;
        if (!arena.regionsOpen) {
            if (bot.walk == null || random.nextInt(6) == 0) {
                Location home = arena.spawn(bot.participant);
                bot.walk = home.add(random.nextInt(17) - 8, 0, random.nextInt(17) - 8);
                if (arena.mayStand(bot.participant.team, bot.walk)) {
                    bot.body.getPathfinder().moveTo(bot.walk, 0.9);
                }
            } else if (random.nextInt(4) == 0) {
                bot.body.swingMainHand();
            }
            return;
        }
        bot.stuck = moved || enemy != null && at.distanceSquared(enemy.getLocation()) < 16 ? 0 : bot.stuck + 1;
        Location center = arena.stage().at(arena.meta().spectator);
        center.setX(HazardManager.centerX(arena));
        center.setZ(HazardManager.centerZ(arena));
        center.setY(center.getWorld().getHighestBlockYAt(center) + 1);
        Location goal = enemy != null ? enemy.getLocation() : arena.state() == GameState.DEATHMATCH ? center : farGoal(bot, at, center);
        if (bot.stuck >= 5) {
            // Low obstacles and corners: a hop to a random side usually frees it.
            bot.stuck = 0;
            bot.body.getPathfinder().stopPathfinding();
            bot.body.setVelocity(new org.bukkit.util.Vector(random.nextDouble() * 0.6 - 0.3, 0.45, random.nextDouble() * 0.6 - 0.3));
            return;
        }
        bot.body.getPathfinder().moveTo(BotNavigator.next(arena, at, goal), enemy != null ? 1.25 : 1.1);
    }

    /** With nobody in sight: to the middle first, then to the nearest enemy wherever they are. */
    private Location farGoal(Bot bot, Location at, Location center) {
        ArenaInstance arena = bot.arena;
        if (arena.elapsed < 45 && !arena.inCenter(at.getX(), at.getY(), at.getZ())) {
            return center;
        }
        LivingEntity nearest = enemies(bot, at).stream().min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(at))).orElse(null);
        return nearest == null ? center : nearest.getLocation();
    }

    private LivingEntity enemy(Bot bot, Location at) {
        return enemies(bot, at).stream().filter(e -> e.getLocation().distanceSquared(at) <= SIGHT * SIGHT)
                .sorted(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(at))).limit(3)
                .filter(e -> clear(at, e)).findFirst().orElse(null);
    }

    private static boolean clear(Location at, LivingEntity enemy) {
        Location eyes = at.clone().add(0, 1.6, 0);
        org.bukkit.util.Vector way = enemy.getEyeLocation().toVector().subtract(eyes.toVector());
        double length = way.length();
        return length < 1 || at.getWorld().rayTraceBlocks(eyes, way, length, FluidCollisionMode.NEVER, true) == null;
    }

    private List<LivingEntity> enemies(Bot bot, Location at) {
        List<LivingEntity> list = new ArrayList<>();
        for (Participant other : bot.arena.alive()) {
            if (other.team == bot.participant.team || other.isProtected()) {
                continue;
            }
            Bot otherBot = bots.get(other.id);
            LivingEntity entity = other.bot ? otherBot == null ? null : otherBot.body : other.player();
            if (entity != null && !entity.isDead() && entity.getWorld() == at.getWorld() && !(entity instanceof Player player && player.getGameMode() != GameMode.SURVIVAL)) {
                list.add(entity);
            }
        }
        return list;
    }

    // ---------------------------------------------------------------- events

    private Side side(Entity entity) {
        if (entity instanceof Player player) {
            Participant participant = arenas.fighter(player);
            return participant == null ? null : new Side(arenas.of(player), participant);
        }
        Bot bot = entity == null ? null : bodies.get(entity.getUniqueId());
        return bot == null ? null : new Side(bot.arena, bot.participant);
    }

    private Entity attacker(EntityDamageByEntityEvent event) {
        Player player = CombatManager.source(event.getDamager());
        return player != null ? player : event.getDamager();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Bot bot = bodies.get(event.getEntity().getUniqueId());
        if (bot != null && (!bot.arena.state().isPlaying() || bot.participant.isProtected() && event.getCause() != EntityDamageEvent.DamageCause.VOID)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        Entity attacker = attacker(event);
        if (!bodies.containsKey(attacker.getUniqueId()) && !bodies.containsKey(event.getEntity().getUniqueId())) {
            return;
        }
        Side from = side(attacker);
        Side to = side(event.getEntity());
        if (to == null && !(event.getEntity() instanceof Player) || from == null && !(attacker instanceof Player)) {
            return;
        }
        if (from == null || to == null || from.arena != to.arena || !from.arena.state().isCombat() || !from.arena.rules().pvp || to.participant.isProtected()
                || from.participant.team == to.participant.team && !from.arena.rules().friendlyFire) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent event) {
        Entity attacker = attacker(event);
        Bot victim = bodies.get(event.getEntity().getUniqueId());
        if (victim != null) {
            victim.lastHurt = now;
        } else if (!bodies.containsKey(attacker.getUniqueId())) {
            return;
        }
        Side from = side(attacker);
        Side to = side(event.getEntity());
        if (from == null || to == null || from.participant.team == to.participant.team || !(event.getEntity() instanceof LivingEntity living)) {
            return;
        }
        double real = Math.min(event.getFinalDamage(), living.getHealth() + living.getAbsorptionAmount());
        to.arena.combat().record(to.participant.id, from.participant.id, CombatManager.cause(event.getDamager()), real);
        from.participant.add(Stat.DAMAGE_DEALT, Math.round(real));
        to.participant.add(Stat.DAMAGE_RECEIVED, Math.round(real));
        from.participant.protectedUntil = 0;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent event) {
        Bot bot = bodies.remove(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        bot.body = null;
        if (bot.arena.state().isPlaying() && games.botDied(bot.arena, bot.participant, event.getEntity().getLocation())) {
            UUID match = bot.arena.matchId;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (bot.arena.matchId.equals(match) && bot.arena.state().isPlaying() && bot.participant.isAlive() && bots.get(bot.participant.id) == bot) {
                    spawn(bot.arena, bot.participant);
                }
            }, 40);
        }
    }

    /** A zombie would become a drowned under water. */
    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (bodies.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // ---------------------------------------------------------------- messages

    /** Tells everyone in the arena, because the match will not count. */
    public void announce(ArenaInstance arena, String key, int count) {
        messages.send(arena.audience(), key, "count", count, "players", arena.participants().size(), "max", arena.rules().maximumPlayers());
    }
}
