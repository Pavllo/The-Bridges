package com.mineplexbridges.statistics;

import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.storage.PlayerRepository;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Rankings, refreshed in the background so that opening a menu never waits for the database. */
public final class LeaderboardService {

    public static final List<String> CATEGORIES = List.of("wins", "kills", "level", "coins", "assists", "ores_mined", "bridges_crossed", "playtime");
    private static final int SIZE = 10;

    private final PlayerRepository repository;
    private final SchedulerAdapter scheduler;
    private final Map<String, List<PlayerRepository.Ranked>> cache = new ConcurrentHashMap<>();

    public LeaderboardService(PlayerRepository repository, SchedulerAdapter scheduler) {
        this.repository = repository;
        this.scheduler = scheduler;
    }

    public void start(Runnable refreshed) {
        refresh(refreshed);
        scheduler.timer(20 * 60, () -> refresh(refreshed));
    }

    private void refresh(Runnable refreshed) {
        for (String category : CATEGORIES) {
            boolean last = category.equals(CATEGORIES.get(CATEGORIES.size() - 1));
            scheduler.sync(repository.top(category, SIZE), list -> {
                cache.put(category, list);
                if (last) {
                    refreshed.run();
                }
            });
        }
    }

    public List<PlayerRepository.Ranked> top(String category) {
        return cache.getOrDefault(category, List.of());
    }
}
