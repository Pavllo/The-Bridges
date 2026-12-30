package com.mineplexbridges.config;

import com.mineplexbridges.economy.LevelCurve;
import com.mineplexbridges.economy.RewardRules;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.List;
import java.util.Map;

/** Everything read from the configuration folder. Replaced as a whole on reload and never changed in place. */
public record Settings(YamlConfiguration general, YamlConfiguration storage, YamlConfiguration economy, YamlConfiguration rewards,
                       YamlConfiguration matchmaking, YamlConfiguration performance, YamlConfiguration scoreboards, YamlConfiguration guis,
                       YamlConfiguration lobby, Map<String, Ruleset> modes, Map<String, KitDefinition> kits,
                       Map<String, AbilityDefinition> abilities, Map<String, ProgressDefinition> quests,
                       Map<String, ProgressDefinition> achievements, Map<String, CosmeticDefinition> cosmetics,
                       Map<String, YamlConfiguration> maps, Map<String, YamlConfiguration> loot, List<String> problems) {

    public RewardRules rewardRules(double multiplier) {
        YamlConfiguration r = rewards;
        return new RewardRules(scaled("rewards.win", 150, multiplier), scaled("rewards.kill", 15, multiplier), scaled("rewards.assist", 5, multiplier),
                scaled("rewards.completion", 25, multiplier), scaled("rewards.first-win-of-day", 100, 1), Math.max(0, r.getInt("rewards.max-paid-kills", 20)),
                Math.max(0, r.getInt("rewards.minimum-seconds", 60)), Math.max(0, r.getInt("experience.win", 100)), Math.max(0, r.getInt("experience.kill", 10)),
                Math.max(0, r.getInt("experience.completion", 25)));
    }

    private int scaled(String path, int fallback, double multiplier) {
        return (int) Math.round(Math.max(0, Math.min(1_000_000, rewards.getInt(path, fallback))) * multiplier);
    }

    public LevelCurve levels() {
        return new LevelCurve(Math.max(1, rewards.getInt("experience.level-base", 100)), Math.max(0, rewards.getInt("experience.level-step", 50)),
                Math.max(1, rewards.getInt("experience.max-level", 100)));
    }

    public Ruleset defaultMode() {
        Ruleset mode = modes.get(general.getString("general.default-mode", "classic").toLowerCase(java.util.Locale.ROOT));
        return mode != null ? mode : modes.values().iterator().next();
    }

    public int performance(String key, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, performance.getInt("performance." + key, fallback)));
    }
}
