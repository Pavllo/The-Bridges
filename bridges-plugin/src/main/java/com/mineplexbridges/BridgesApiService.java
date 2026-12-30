package com.mineplexbridges;

import com.mineplexbridges.api.ArenaView;
import com.mineplexbridges.api.BridgesApi;
import com.mineplexbridges.api.PlayerView;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.statistics.Stat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Registered with the server's service manager under {@link BridgesApi}. */
final class BridgesApiService implements BridgesApi {

    private final ConfigManager config;
    private final ArenaManager arenas;
    private final GameManager games;
    private final PlayerProfileManager profiles;
    private final EconomyManager economy;

    BridgesApiService(ConfigManager config, ArenaManager arenas, GameManager games, PlayerProfileManager profiles, EconomyManager economy) {
        this.config = config;
        this.arenas = arenas;
        this.games = games;
        this.profiles = profiles;
        this.economy = economy;
    }

    private static ArenaView view(ArenaInstance arena) {
        return new ArenaView(arena.id(), arena.rules().id, arena.stage() == null ? null : arena.meta().id, arena.state().name(), arena.participants().size(),
                arena.rules().minimumPlayers, arena.rules().maximumPlayers(), arena.isJoinable());
    }

    @Override
    public Collection<ArenaView> arenas() {
        return arenas.all().stream().map(BridgesApiService::view).toList();
    }

    @Override
    public Optional<ArenaView> arenaOf(UUID player) {
        return Optional.ofNullable(arenas.of(player)).map(BridgesApiService::view);
    }

    @Override
    public Optional<PlayerView> player(UUID player) {
        PlayerProfile p = profiles.get(player);
        return p == null ? Optional.empty() : Optional.of(new PlayerView(p.name(), p.coins(), p.experience(), config.get().levels().level(p.experience()), p.stat(Stat.WINS),
                p.stat(Stat.LOSSES), p.stat(Stat.KILLS), p.stat(Stat.DEATHS), p.selectedKit()));
    }

    @Override
    public CompletableFuture<Optional<Long>> changeCoins(UUID player, long amount, String reason, String key) {
        return economy.change(player, amount, reason, key);
    }

    @Override
    public boolean join(UUID player, String arenaId) {
        Player online = Bukkit.getPlayer(player);
        ArenaInstance arena = arenas.get(arenaId);
        return online != null && arena != null && games.join(online, arena) == GameManager.JoinResult.JOINED;
    }

    @Override
    public boolean leave(UUID player) {
        Player online = Bukkit.getPlayer(player);
        return online != null && games.leave(online);
    }
}
