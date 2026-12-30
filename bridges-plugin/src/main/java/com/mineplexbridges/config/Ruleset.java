package com.mineplexbridges.config;

import com.mineplexbridges.bridges.BridgePattern;
import com.mineplexbridges.generator.ArenaSize;
import com.mineplexbridges.team.TeamColor;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** All gameplay rules of one mode. Immutable, so a running match is never affected by a reload. */
public final class Ruleset {

    public record ZoneShrink(boolean enabled, double finalRadius, int seconds, double damage) { }

    public record Objective(boolean enabled, int holdSeconds, boolean wins) { }

    public record Pressure(boolean enabled, int intervalSeconds, double step) { }

    public final String id;
    public final boolean enabled;
    public final ArenaSize size;
    public final int teams;
    public final int playersPerTeam;
    public final int minimumPlayers;
    public final boolean friendlyFire;
    public final List<TeamColor> colors;
    public final int countdown;
    public final Set<Integer> announceAt;
    public final int preparation;
    public final int activation;
    public final int deathmatchAfter;
    public final int matchLimit;
    public final int ending;
    public final boolean respawnInPreparation;
    public final boolean keepInventory;
    public final int lives;
    public final int protection;
    public final boolean hunger;
    public final boolean regeneration;
    public final boolean pvp;
    public final boolean place;
    public final boolean breaking;
    public final int buildHeight;
    public final boolean crafting;
    public final boolean enchanting;
    public final boolean potions;
    public final boolean explosions;
    public final double smeltingSpeed;
    public final double miningSpeed;
    public final boolean fortune;
    public final boolean autoSmelt;
    public final boolean mobs;
    public final int oreRegeneration;
    public final double waterDamage;
    public final double waterDamageLater;
    public final int waterInterval;
    public final boolean waterWarning;
    public final double waterKnockback;
    public final boolean placedWaterHurts;
    public final boolean boats;
    public final boolean ice;
    public final boolean voidDeath;
    public final boolean bridgesAnimated;
    public final BridgePattern bridgePattern;
    public final int bridgeWidth;
    public final int bridgeWarning;
    public final int bridgeAnimation;
    public final boolean bridgesDestroyable;
    public final boolean bridgesRegenerate;
    public final int bridgeRegenerationDelay;
    public final boolean bridgeParticles;
    public final boolean bridgeSounds;
    public final int lootRefill;
    public final Objective centerObjective;
    public final ZoneShrink border;
    public final Objective deathmatchObjective;
    public final boolean decay;
    public final int decayColumns;
    public final boolean trackingCompass;
    public final Pressure pressure;
    public final int lightning;
    public final Set<String> kitCategories;
    public final Set<String> kitInclude;
    public final Set<String> kitExclude;
    public final String defaultKit;
    public final double rewardMultiplier;

    public Ruleset(Reader r) {
        id = r.id("id");
        enabled = r.bool("enabled", true);
        size = r.oneOf("size", ArenaSize.class, ArenaSize.CLASSIC);
        teams = r.integer("teams.count", 4, 2, 8);
        playersPerTeam = r.integer("teams.players-per-team", 10, 1, 50);
        minimumPlayers = r.integer("teams.minimum-players", 8, 2, teams * playersPerTeam);
        friendlyFire = r.bool("teams.friendly-fire", false);
        List<TeamColor> list = new ArrayList<>();
        for (String name : r.section().getStringList("teams.colors")) {
            TeamColor color = r.parse("teams.colors", name, TeamColor.class, null);
            if (color != null && !list.contains(color)) {
                list.add(color);
            }
        }
        for (TeamColor color : TeamColor.values()) {
            if (list.size() < teams && !list.contains(color)) {
                list.add(color);
            }
        }
        colors = List.copyOf(list.subList(0, teams));
        countdown = r.integer("timers.countdown-seconds", 30, 3, 600);
        announceAt = Set.copyOf(new HashSet<>(r.section().getIntegerList("timers.announce-at")));
        preparation = r.integer("timers.preparation-seconds", 600, 5, 7200);
        activation = r.integer("timers.bridge-activation-seconds", 15, 5, 300);
        deathmatchAfter = r.integer("timers.deathmatch-after-seconds", 1200, 10, 14400);
        matchLimit = r.integer("timers.match-limit-seconds", 2400, deathmatchAfter + 10, 21600);
        ending = r.integer("timers.ending-seconds", 12, 3, 120);
        respawnInPreparation = r.bool("respawn.during-preparation", true);
        keepInventory = r.bool("respawn.keep-inventory-in-preparation", true);
        lives = r.integer("respawn.lives-after-bridges", 0, 0, 100);
        protection = r.integer("respawn.protection-seconds", 5, 0, 60);
        hunger = r.bool("player.hunger", true);
        regeneration = r.bool("player.natural-regeneration", true);
        pvp = r.bool("player.pvp-after-bridges", true);
        place = r.bool("building.place", true);
        breaking = r.bool("building.break", true);
        buildHeight = r.integer("building.height-above-spawn", 40, 5, 200);
        crafting = r.bool("survival.crafting", true);
        enchanting = r.bool("survival.enchanting", true);
        potions = r.bool("survival.potions", true);
        explosions = r.bool("survival.explosions", true);
        smeltingSpeed = r.number("survival.smelting-speed", 1, 0.1, 50);
        miningSpeed = r.number("survival.mining-speed", 1, 0.1, 20);
        fortune = r.bool("survival.fortune", true);
        autoSmelt = r.bool("survival.auto-smelt", false);
        mobs = r.bool("survival.mob-spawning", false);
        oreRegeneration = r.integer("survival.ore-regeneration-seconds", 0, 0, 7200);
        waterDamage = r.number("water.damage", 2, 0, 100);
        waterDamageLater = r.number("water.damage-after-bridges", waterDamage, 0, 100);
        waterInterval = r.integer("water.interval-ticks", 20, 5, 200);
        waterWarning = r.bool("water.warning", true);
        waterKnockback = r.number("water.knockback", 0.35, 0, 3);
        placedWaterHurts = r.bool("water.placed-water-hurts", false);
        boats = r.bool("water.boats", false);
        ice = r.bool("water.ice", false);
        voidDeath = r.bool("void.instant-death", true);
        bridgesAnimated = r.bool("bridges.animated", true);
        bridgePattern = r.oneOf("bridges.pattern", BridgePattern.class, BridgePattern.BOTH_ENDS);
        bridgeWidth = r.integer("bridges.width", 5, 3, 11);
        bridgeWarning = r.integer("bridges.warning-seconds", 3, 0, 30);
        bridgeAnimation = r.integer("bridges.animation-seconds", 10, 1, 120);
        bridgesDestroyable = r.bool("bridges.destroyable", false);
        bridgesRegenerate = r.bool("bridges.regeneration.enabled", false);
        bridgeRegenerationDelay = r.integer("bridges.regeneration.after-seconds", 20, 1, 3600);
        bridgeParticles = r.bool("bridges.particles", true);
        bridgeSounds = r.bool("bridges.sounds", true);
        lootRefill = r.integer("center.loot-refill-seconds", 0, 0, 7200);
        centerObjective = objective(r, "center.objective");
        border = new ZoneShrink(r.bool("deathmatch.border.enabled", true), r.number("deathmatch.border.final-radius", 18, 3, 500),
                r.integer("deathmatch.border.shrink-seconds", 240, 5, 7200), r.number("deathmatch.border.damage", 2, 0, 100));
        Objective late = objective(r, "deathmatch.objective");
        deathmatchObjective = new Objective(late.enabled(), late.holdSeconds(), true);
        decay = r.bool("deathmatch.island-decay.enabled", false);
        decayColumns = r.integer("deathmatch.island-decay.columns-per-second", 60, 1, 500);
        trackingCompass = r.bool("deathmatch.compass.enabled", true);
        pressure = new Pressure(r.bool("deathmatch.pressure.enabled", false), r.integer("deathmatch.pressure.interval-seconds", 10, 1, 600),
                r.number("deathmatch.pressure.damage-step", 0.5, 0, 20));
        lightning = r.integer("environment.lightning-interval-seconds", 0, 0, 3600);
        kitCategories = upper(r.section().getStringList("kits.categories"));
        kitInclude = Set.copyOf(r.section().getStringList("kits.include"));
        kitExclude = Set.copyOf(r.section().getStringList("kits.exclude"));
        defaultKit = r.section().getString("kits.default", "miner");
        rewardMultiplier = r.number("rewards.multiplier", 1, 0, 100);
    }

    private static Objective objective(Reader r, String path) {
        return new Objective(r.bool(path + ".enabled", false), r.integer(path + ".hold-seconds", 45, 5, 3600),
                "WIN".equalsIgnoreCase(r.section().getString(path + ".reward", "EFFECTS")));
    }

    private static Set<String> upper(List<String> list) {
        Set<String> set = new HashSet<>();
        list.forEach(text -> set.add(text.toUpperCase(Locale.ROOT)));
        return Set.copyOf(set);
    }

    public int maximumPlayers() {
        return teams * playersPerTeam;
    }

    /** Reads values with a range check. Problems are collected instead of thrown. */
    public static final class Reader {

        private final ConfigurationSection section;
        private final String file;
        private final List<String> problems;

        public Reader(ConfigurationSection section, String file, List<String> problems) {
            this.section = section;
            this.file = file;
            this.problems = problems;
        }

        public ConfigurationSection section() {
            return section;
        }

        public void problem(String path, String text) {
            problems.add(file + " > " + path + ": " + text);
        }

        public String id(String path) {
            String value = String.valueOf(section.getString(path)).toLowerCase(Locale.ROOT);
            if (!com.mineplexbridges.utilities.SafeNames.isId(value)) {
                throw new IllegalArgumentException(file + " > " + path + ": '" + value + "' is not a valid id");
            }
            return value;
        }

        public boolean bool(String path, boolean fallback) {
            if (!section.isBoolean(path)) {
                if (section.contains(path)) {
                    problem(path, "expected true or false, using " + fallback);
                }
                return fallback;
            }
            return section.getBoolean(path);
        }

        public int integer(String path, int fallback, int min, int max) {
            return (int) Math.round(number(path, fallback, min, max));
        }

        public double number(String path, double fallback, double min, double max) {
            if (section.contains(path) && !(section.get(path) instanceof Number)) {
                problem(path, "expected a number, using " + fallback);
            }
            double value = section.get(path) instanceof Number n ? n.doubleValue() : fallback;
            double clamped = Math.max(min, Math.min(max, value));
            if (clamped != value) {
                problem(path, value + " is outside " + min + " to " + max + ", using " + clamped);
            }
            return clamped;
        }

        public <E extends Enum<E>> E oneOf(String path, Class<E> type, E fallback) {
            return parse(path, section.getString(path, fallback.name()), type, fallback);
        }

        public <E extends Enum<E>> E parse(String path, String value, Class<E> type, E fallback) {
            try {
                return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                problem(path, "'" + value + "' is not one of " + List.of(type.getEnumConstants()) + ", using " + fallback);
                return fallback;
            }
        }
    }
}
