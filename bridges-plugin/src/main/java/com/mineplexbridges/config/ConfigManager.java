package com.mineplexbridges.config;

import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.storage.StorageSettings;
import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.logging.Logger;

/**
 * Reads the configuration folder into a {@link Settings} snapshot. Missing files are written from the jar, missing
 * keys fall back to the shipped defaults, and a broken file never replaces a working configuration.
 */
public final class ConfigManager {

    public static final List<String> FILES = List.of("config.yml", "storage.yml", "economy.yml", "rewards.yml", "matchmaking.yml", "performance.yml",
            "scoreboards.yml", "guis.yml", "lobby.yml", "kits.yml", "abilities.yml", "quests.yml", "achievements.yml", "cosmetics.yml", "lang_hr.yml", "lang_en.yml");
    public static final List<String> MODES = List.of("classic", "duels", "doubles", "squads", "mega", "modern", "void");
    public static final List<String> ARENAS = List.of("classic-1", "duels-1", "doubles-1", "squads-1", "mega-1", "modern-1", "void-1");
    public static final List<String> LOOT = List.of("common", "uncommon", "rare", "epic", "legendary");

    private final Path folder;
    private final Logger logger;
    private final List<String> builtInMaps;
    private volatile Settings settings;

    public ConfigManager(Path folder, Logger logger, List<String> builtInMaps) {
        this.folder = folder;
        this.logger = logger;
        this.builtInMaps = builtInMaps;
    }

    public Settings get() {
        return settings;
    }

    public Path folder() {
        return folder;
    }

    /** Writes default files that do not exist. Example arenas are only written on the very first start. */
    public void installDefaults() throws IOException {
        boolean firstStart = !Files.exists(folder.resolve("arenas"));
        List<String> names = new ArrayList<>(FILES);
        MODES.forEach(mode -> names.add("modes/" + mode + ".yml"));
        LOOT.forEach(tier -> names.add("loot/" + tier + ".yml"));
        builtInMaps.forEach(map -> names.add("maps/" + map + ".yml"));
        if (firstStart) {
            ARENAS.forEach(arena -> names.add("arenas/" + arena + ".yml"));
        }
        Files.createDirectories(folder.resolve("arenas"));
        for (String name : names) {
            Path target = folder.resolve(name);
            if (!Files.exists(target)) {
                Files.createDirectories(target.getParent());
                try (InputStream in = resource(name)) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static InputStream resource(String name) throws IOException {
        InputStream in = ConfigManager.class.getResourceAsStream("/" + name);
        if (in == null) {
            throw new IOException("Missing in the jar: " + name);
        }
        return in;
    }

    /** Loads everything. Throws when a file cannot be read at all; the previous settings then stay active. */
    public Settings load() throws IOException {
        List<String> problems = new ArrayList<>();
        YamlConfiguration general = yaml("config.yml", true);
        YamlConfiguration abilitiesFile = yaml("abilities.yml", false);
        Map<String, AbilityDefinition> abilities = entries(abilitiesFile, "abilities", "abilities.yml", problems, AbilityDefinition::new);
        Map<String, KitDefinition> kits = entries(yaml("kits.yml", false), "kits", "kits.yml", problems, KitDefinition::new);
        kits.values().forEach(kit -> kit.abilities.stream().filter(a -> !abilities.containsKey(a))
                .forEach(a -> problems.add("kits.yml > " + kit.id + ": unknown ability '" + a + "'")));
        Map<String, ProgressDefinition> quests = progress("quests.yml", "quests", problems);
        quests.values().removeIf(quest -> {
            boolean wrong = !quest.period().equals("DAILY") && !quest.period().equals("WEEKLY");
            if (wrong) {
                problems.add("quests.yml > " + quest.id() + ": period must be DAILY or WEEKLY");
            }
            return wrong;
        });
        Map<String, Ruleset> modes = new LinkedHashMap<>();
        for (String name : names("modes")) {
            try {
                Ruleset rules = new Ruleset(new Ruleset.Reader(yaml("modes/" + name + ".yml", MODES.contains(name)), "modes/" + name + ".yml", problems));
                modes.put(rules.id, rules);
                if (!kits.containsKey(rules.defaultKit)) {
                    problems.add("modes/" + name + ".yml > kits.default: unknown kit '" + rules.defaultKit + "'");
                }
            } catch (IllegalArgumentException e) {
                problems.add(e.getMessage());
            }
        }
        if (modes.isEmpty()) {
            throw new IOException("No usable file in the modes folder");
        }
        Settings loaded = new Settings(general, yaml("storage.yml", true), yaml("economy.yml", true), yaml("rewards.yml", true), yaml("matchmaking.yml", true),
                yaml("performance.yml", true), yaml("scoreboards.yml", true), yaml("guis.yml", true), yaml("lobby.yml", true), Collections.unmodifiableMap(modes),
                Collections.unmodifiableMap(kits), Collections.unmodifiableMap(abilities), Collections.unmodifiableMap(quests),
                Collections.unmodifiableMap(progress("achievements.yml", "achievements", problems)), Collections.unmodifiableMap(cosmetics(problems)),
                folder("maps"), folder("loot"), List.copyOf(problems));
        if (!modes.containsKey(general.getString("general.default-mode", "").toLowerCase(Locale.ROOT))) {
            logger.warning("config.yml > general.default-mode: unknown mode, using " + loaded.defaultMode().id);
        }
        problems.forEach(problem -> logger.warning("Configuration: " + problem));
        settings = loaded;
        return loaded;
    }

    private Map<String, YamlConfiguration> folder(String name) throws IOException {
        Map<String, YamlConfiguration> map = new LinkedHashMap<>();
        for (String file : names(name)) {
            map.put(file, yaml(name + "/" + file + ".yml", false));
        }
        return Collections.unmodifiableMap(map);
    }

    public List<String> names(String sub) throws IOException {
        Path dir = folder.resolve(sub);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (var files = Files.list(dir)) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".yml")).map(f -> f.substring(0, f.length() - 4)).filter(SafeNames::isId).sorted().toList();
        }
    }

    public YamlConfiguration yaml(String name, boolean withDefaults) throws IOException {
        Path file = folder.resolve(name);
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            if (Files.exists(file)) {
                yaml.loadFromString(Files.readString(file));
            }
        } catch (InvalidConfigurationException e) {
            throw new IOException(name + " is not valid YAML: " + e.getMessage(), e);
        }
        if (withDefaults) {
            try (InputStream in = resource(name)) {
                yaml.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        }
        return yaml;
    }

    /** Writes through a temporary file, so a crash cannot leave half a file behind. */
    public void save(String name, YamlConfiguration yaml) throws IOException {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, yaml.saveToString());
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static <T> Map<String, T> entries(YamlConfiguration yaml, String root, String file, List<String> problems, BiFunction<String, Ruleset.Reader, T> factory) {
        Map<String, T> map = new LinkedHashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection(root);
        if (section == null) {
            problems.add(file + ": missing section '" + root + "'");
            return map;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (!SafeNames.isId(id) || entry == null) {
                problems.add(file + " > " + id + ": not a valid entry");
                continue;
            }
            try {
                map.put(id, factory.apply(id, new Ruleset.Reader(entry, file + " > " + id, problems)));
            } catch (IllegalArgumentException e) {
                problems.add(file + " > " + id + ": " + e.getMessage());
            }
        }
        return map;
    }

    private Map<String, ProgressDefinition> progress(String file, String root, List<String> problems) throws IOException {
        return entries(yaml(file, false), root, file, problems, (id, r) -> new ProgressDefinition(id, r.section().getString("period", "").toUpperCase(Locale.ROOT),
                Stat.valueOf(r.section().getString("stat", "").toUpperCase(Locale.ROOT)), (long) r.number("target", 1, 1, 1e12), (long) r.number("reward", 0, 0, 1e9),
                r.section().getString("icon", "PAPER")));
    }

    private Map<String, CosmeticDefinition> cosmetics(List<String> problems) throws IOException {
        return entries(yaml("cosmetics.yml", false), "cosmetics", "cosmetics.yml", problems, (id, r) -> new CosmeticDefinition(id,
                CosmeticDefinition.Category.valueOf(r.section().getString("category", "").toUpperCase(Locale.ROOT)), (long) r.number("price", 0, 0, 1e9),
                r.section().getString("icon", "PAPER"), r.section().getString("particle", ""), r.section().getString("sound", ""), r.section().getString("permission", "")));
    }

    public StorageSettings storage(Map<String, String> environment) {
        YamlConfiguration s = settings.storage();
        String type = s.getString("storage.type", "SQLITE").toUpperCase(Locale.ROOT);
        StorageSettings.Type resolved;
        try {
            resolved = StorageSettings.Type.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("storage.yml > storage.type: use SQLITE, MYSQL or MARIADB");
        }
        String file = s.getString("storage.sqlite.file", "bridges.db");
        if (!file.matches("[A-Za-z0-9_.-]+") || file.startsWith(".")) {
            throw new IllegalArgumentException("storage.yml > storage.sqlite.file: use a plain file name");
        }
        String path = "storage.mysql.";
        return new StorageSettings(resolved, folder.resolve(file), environment.getOrDefault("BRIDGES_DB_HOST", s.getString(path + "host")),
                Integer.parseInt(environment.getOrDefault("BRIDGES_DB_PORT", String.valueOf(s.getInt(path + "port")))),
                environment.getOrDefault("BRIDGES_DB_NAME", s.getString(path + "database")), environment.getOrDefault("BRIDGES_DB_USER", s.getString(path + "username")),
                environment.getOrDefault("BRIDGES_DB_PASSWORD", s.getString(path + "password")), Math.max(1, Math.min(50, s.getInt(path + "pool-size"))),
                sslMode(s.getString(path + "ssl-mode", "disable")), Math.max(100, s.getInt("storage.queue-limit")));
    }

    private static String sslMode(String value) {
        if (!List.of("disable", "trust", "verify-ca", "verify-full").contains(value)) {
            throw new IllegalArgumentException("storage.yml > storage.mysql.ssl-mode: use disable, trust, verify-ca or verify-full");
        }
        return value;
    }
}
