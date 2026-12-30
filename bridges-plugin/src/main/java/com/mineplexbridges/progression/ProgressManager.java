package com.mineplexbridges.progression;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.ProgressDefinition;
import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.storage.PlayerRepository;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Quests, achievements and the optional season. All of them are driven by the statistics of finished matches. */
public final class ProgressManager {

    private final ConfigManager config;
    private final PlayerRepository repository;
    private final EconomyManager economy;
    private final MessageService messages;
    private final Effects effects;
    private final SchedulerAdapter scheduler;

    public ProgressManager(ConfigManager config, PlayerRepository repository, EconomyManager economy, MessageService messages, Effects effects, SchedulerAdapter scheduler) {
        this.config = config;
        this.repository = repository;
        this.economy = economy;
        this.messages = messages;
        this.effects = effects;
        this.scheduler = scheduler;
    }

    public void syncDefinitions() {
        repository.syncDefinitions(config.get().achievements().values().stream().map(ProgressManager::definition).toList(),
                config.get().quests().values().stream().map(ProgressManager::definition).toList());
    }

    private static PlayerRepository.Definition definition(ProgressDefinition d) {
        return new PlayerRepository.Definition(d.id(), d.period(), d.stat(), d.target(), d.reward());
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.systemDefault());
    }

    static String period(String type, LocalDate date) {
        return type.equals("WEEKLY") ? date.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)) : date.toString();
    }

    public List<ProgressDefinition> quests(String period) {
        return config.get().quests().values().stream().filter(q -> q.period().equals(period)).toList();
    }

    public PlayerProfile.QuestProgress progress(PlayerProfile profile, ProgressDefinition quest) {
        String now = period(quest.period(), today());
        PlayerProfile.QuestProgress stored = profile.quests().get(quest.id());
        return stored == null || !stored.period().equals(now) ? new PlayerProfile.QuestProgress(now, 0, false) : stored;
    }

    /** Applies the statistics of one stored match. The profile already contains them. */
    public void matchFinished(PlayerProfile profile, Map<Stat, Long> gained, long experience, Player player) {
        for (ProgressDefinition quest : config.get().quests().values()) {
            long amount = gained.getOrDefault(quest.stat(), 0L);
            PlayerProfile.QuestProgress before = progress(profile, quest);
            if (amount <= 0 || before.claimed() || before.progress() >= quest.target()) {
                continue;
            }
            PlayerProfile.QuestProgress after = new PlayerProfile.QuestProgress(before.period(), Math.min(quest.target(), before.progress() + amount), false);
            profile.quests().put(quest.id(), after);
            repository.saveQuest(profile.id(), quest.id(), after);
            if (after.progress() >= quest.target() && player != null) {
                messages.send(player, "quest.ready", "quest", Text.of("quest." + quest.id()));
            }
        }
        for (ProgressDefinition achievement : config.get().achievements().values()) {
            if (profile.stat(achievement.stat()) >= achievement.target() && profile.achievements().add(achievement.id())) {
                scheduler.sync(repository.unlockAchievement(profile.id(), achievement.id(), achievement.reward()), balance -> balance.ifPresent(value -> {
                    economy.update(profile.id(), value);
                    if (player != null && player.isOnline()) {
                        messages.send(player, "achievement.unlocked", "achievement", Text.of("achievement." + achievement.id()), "amount", achievement.reward());
                        effects.sound(player, "ui.toast.challenge_complete", 0.6f, 1);
                    }
                }), error -> profile.achievements().remove(achievement.id()));
            }
        }
        season(profile, experience, player);
    }

    private void season(PlayerProfile profile, long experience, Player player) {
        var rewards = config.get().rewards();
        if (!rewards.getBoolean("season.enabled", false) || experience <= 0) {
            return;
        }
        String key = "season." + rewards.getString("season.id", "s1");
        long before = seasonExperience(profile);
        profile.putSetting(key, Long.toString(before + experience));
        long reward = Math.max(0, rewards.getLong("season.coins-per-level", 75));
        for (int level = seasonLevel(before) + 1; level <= seasonLevel(before + experience); level++) {
            int reached = level;
            if (reward > 0) {
                economy.change(profile.id(), reward, "season", key + ":" + level + ":" + profile.id());
            }
            if (player != null) {
                messages.send(player, "season.level", "level", reached, "amount", reward);
            }
        }
    }

    public boolean isSeasonEnabled() {
        return config.get().rewards().getBoolean("season.enabled", false);
    }

    public long seasonExperience(PlayerProfile profile) {
        try {
            return Long.parseLong(profile.setting("season." + config.get().rewards().getString("season.id", "s1"), "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public int seasonLevel(long experience) {
        long per = Math.max(1, config.get().rewards().getLong("season.experience-per-level", 250));
        return (int) Math.min(config.get().rewards().getInt("season.max-level", 40), experience / per);
    }

    public void claim(Player player, PlayerProfile profile, ProgressDefinition quest, Consumer<Boolean> done) {
        PlayerProfile.QuestProgress progress = progress(profile, quest);
        if (progress.claimed() || progress.progress() < quest.target()) {
            done.accept(false);
            return;
        }
        profile.quests().put(quest.id(), new PlayerProfile.QuestProgress(progress.period(), progress.progress(), true));
        scheduler.sync(repository.claimQuest(profile.id(), quest.id(), progress.period(), quest.target(), quest.reward()), balance -> {
            balance.ifPresent(value -> economy.update(profile.id(), value));
            if (balance.isPresent() && player.isOnline()) {
                messages.send(player, "quest.claimed", "quest", Text.of("quest." + quest.id()), "amount", quest.reward());
                effects.sound(player, "entity.player.levelup", 0.7f, 1.3f);
            }
            done.accept(balance.isPresent());
        }, error -> {
            profile.quests().put(quest.id(), progress);
            done.accept(false);
        });
    }
}
