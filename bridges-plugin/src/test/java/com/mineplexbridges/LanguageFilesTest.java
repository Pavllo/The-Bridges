package com.mineplexbridges;

import com.mineplexbridges.combat.CombatTracker;
import com.mineplexbridges.config.AbilityDefinition;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.statistics.LeaderboardService;
import com.mineplexbridges.team.TeamColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Every text the code or the shipped configuration asks for exists, in both languages and with the same values. */
class LanguageFilesTest {

    private static final Set<String> ROOTS = Set.of("error", "help", "lobby", "queue", "chat", "party", "state", "game", "title", "spectator", "economy", "kit", "ability",
            "cosmetics", "quest", "achievement", "season", "leaderboard", "stats", "settings", "scoreboard", "bossbar", "hologram", "hotbar", "gui", "admin", "word");

    private static YamlConfiguration yaml(String name) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(LanguageFilesTest.class.getResourceAsStream("/" + name), StandardCharsets.UTF_8));
    }

    private static final YamlConfiguration HR = yaml("lang_hr.yml");
    private static final YamlConfiguration EN = yaml("lang_en.yml");

    private static Set<String> leaves(YamlConfiguration yaml) {
        return yaml.getKeys(true).stream().filter(key -> !yaml.isConfigurationSection(key)).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> placeholders(YamlConfiguration yaml, String key) {
        Matcher matcher = Pattern.compile("\\{([a-z_]+)").matcher(String.valueOf(yaml.get(key)));
        Set<String> names = new TreeSet<>();
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    @Test
    void bothLanguagesHaveTheSameTextsAndValues() {
        assertEquals(leaves(EN), leaves(HR));
        for (String key : leaves(EN)) {
            assertEquals(placeholders(EN, key), placeholders(HR, key), key);
        }
    }

    private static String sources() throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                all.append(Files.readString(file));
            }
        }
        return all.toString();
    }

    private static void require(Set<String> missing, String key) {
        if (!HR.contains(key)) {
            missing.add(key);
        }
    }

    @Test
    void everyKeyInTheCodeExists() throws IOException {
        String code = sources();
        Set<String> missing = new TreeSet<>();
        Matcher literal = Pattern.compile("(?:messages\\(?\\)?\\.(?:send|get|list|in|shared|actionBar|title)|Text\\.of|SetupException|gui\\.(?:icon|iconWithStatus|head)|warn|refuse|announce)\\(([^;]*)")
                .matcher(code);
        while (literal.find()) {
            Matcher key = Pattern.compile("\"([a-z]+(?:[.-][a-z_-]+)+)\"(?! \\+)").matcher(literal.group(1));
            while (key.find()) {
                if (ROOTS.contains(key.group(1).split("\\.")[0]) && key.group(1).contains(".")) {
                    require(missing, key.group(1));
                }
            }
        }
        Matcher menu = Pattern.compile("gui\\.create\\(player, \"([a-z-]+)\"").matcher(code);
        while (menu.find()) {
            require(missing, "gui." + menu.group(1) + ".title");
        }
        assertEquals(Set.of(), missing);
    }

    @Test
    void everyConfiguredThingHasItsTexts() {
        Set<String> missing = new TreeSet<>();
        for (GameState state : GameState.values()) {
            require(missing, "state." + lower(state));
        }
        for (TeamColor color : TeamColor.values()) {
            require(missing, "team." + lower(color));
        }
        for (CombatTracker.Cause cause : CombatTracker.Cause.values()) {
            require(missing, "game.kill." + lower(cause));
        }
        for (AbilityDefinition.Trigger trigger : AbilityDefinition.Trigger.values()) {
            require(missing, "trigger." + lower(trigger));
        }
        for (CosmeticDefinition.Category category : CosmeticDefinition.Category.values()) {
            require(missing, "cosmetic-category." + lower(category));
        }
        LeaderboardService.CATEGORIES.forEach(category -> require(missing, "category." + category));
        com.mineplexbridges.config.ConfigManager.MODES.forEach(mode -> List.of("name", "text").forEach(part -> require(missing, "mode." + mode + "." + part)));
        for (String[] file : new String[][] {{"kits.yml", "kits", "kit"}, {"abilities.yml", "abilities", "ability"}}) {
            for (String id : yaml(file[0]).getConfigurationSection(file[1]).getKeys(false)) {
                require(missing, file[2] + "." + id + ".name");
                require(missing, file[2] + "." + id + ".text");
            }
        }
        yaml("quests.yml").getConfigurationSection("quests").getKeys(false).forEach(id -> require(missing, "quest." + id));
        yaml("achievements.yml").getConfigurationSection("achievements").getKeys(false).forEach(id -> require(missing, "achievement." + id));
        ConfigurationSection cosmetics = yaml("cosmetics.yml").getConfigurationSection("cosmetics");
        for (String id : cosmetics.getKeys(false)) {
            require(missing, "cosmetic." + id);
            if (Set.of("TITLE", "CHAT_TAG").contains(cosmetics.getString(id + ".category"))) {
                require(missing, "cosmetic-chat." + id);
            }
        }
        YamlConfiguration lobby = yaml("lobby.yml");
        lobby.getConfigurationSection("hotbar").getKeys(false).forEach(id -> require(missing, "hotbar." + id + ".name"));
        for (String id : lobby.getConfigurationSection("npcs.points").getKeys(false)) {
            require(missing, "npc." + id);
            if (!lobby.getString("npcs.points." + id + ".action", "").startsWith("play")) {
                require(missing, "npc-text." + id);
            }
        }
        YamlConfiguration boards = yaml("scoreboards.yml");
        for (String board : List.of("lobby", "waiting", "preparation", "combat", "spectator")) {
            for (String line : boards.getStringList("scoreboards." + board)) {
                if (!Set.of("blank", "teams", "status").contains(line)) {
                    require(missing, "scoreboard." + line);
                }
            }
        }
        assertEquals(Set.of(), missing);
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
