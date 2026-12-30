package com.mineplexbridges.economy;

import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.config.KitDefinition;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.storage.PlayerRepository;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/** Bridge Coins. The database decides every change; the cached balance follows it. */
public final class EconomyManager {

    public enum Outcome { SUCCESS, INSUFFICIENT, ALREADY_OWNED, BUSY, DISABLED, FAILED }

    private final ConfigManager config;
    private final PlayerRepository repository;
    private final PlayerProfileManager profiles;
    private final SchedulerAdapter scheduler;
    /** Players with a purchase under way; prevents a double click from sending two. */
    private final Set<UUID> buying = new HashSet<>();

    public EconomyManager(ConfigManager config, PlayerRepository repository, PlayerProfileManager profiles, SchedulerAdapter scheduler) {
        this.config = config;
        this.repository = repository;
        this.profiles = profiles;
        this.scheduler = scheduler;
    }

    public boolean isEnabled() {
        return config.get().economy().getBoolean("economy.enabled", true);
    }

    public long balance(UUID id) {
        PlayerProfile profile = profiles.get(id);
        return profile == null ? 0 : profile.coins();
    }

    public CompletableFuture<Optional<Long>> change(UUID id, long amount, String reason, String key) {
        CompletableFuture<Optional<Long>> result = repository.change(id, amount, reason, key);
        scheduler.sync(result, balance -> balance.ifPresent(value -> update(id, value)));
        return result;
    }

    public CompletableFuture<Long> set(UUID id, long amount, String reason) {
        CompletableFuture<Long> result = repository.setBalance(id, amount, reason);
        scheduler.sync(result, value -> update(id, value));
        return result;
    }

    /** While a purchase is under way the cached balance is about to change. */
    public boolean isBuying(UUID id) {
        return buying.contains(id);
    }

    public void update(UUID id, long balance) {
        PlayerProfile profile = profiles.get(id);
        if (profile != null) {
            profile.coins(balance);
        }
    }

    public void buyKit(Player player, KitDefinition kit, BiConsumer<Outcome, Long> callback) {
        if (!kit.enabled || kit.price <= 0) {
            callback.accept(Outcome.FAILED, 0L);
            return;
        }
        long expires = kit.rentHours == 0 ? 0 : System.currentTimeMillis() + TimeUnit.HOURS.toMillis(kit.rentHours);
        buy(player, true, kit.id, kit.price, expires, callback);
    }

    public void buyCosmetic(Player player, CosmeticDefinition cosmetic, BiConsumer<Outcome, Long> callback) {
        buy(player, false, cosmetic.id(), cosmetic.price(), 0, callback);
    }

    private void buy(Player player, boolean kit, String item, long price, long expires, BiConsumer<Outcome, Long> callback) {
        UUID id = player.getUniqueId();
        PlayerProfile profile = profiles.get(id);
        if (!isEnabled() || profile == null) {
            callback.accept(Outcome.DISABLED, 0L);
            return;
        }
        if (!buying.add(id)) {
            callback.accept(Outcome.BUSY, 0L);
            return;
        }
        scheduler.sync(repository.purchase(id, kit, item, price, expires), purchase -> {
            buying.remove(id);
            update(id, purchase.balance());
            if (purchase.result() != PlayerRepository.PurchaseResult.INSUFFICIENT) {
                if (kit) {
                    profile.kits().merge(item, expires, (old, fresh) -> purchase.result() == PlayerRepository.PurchaseResult.SUCCESS ? fresh : old);
                } else {
                    profile.cosmetics().add(item);
                }
            }
            callback.accept(Outcome.valueOf(purchase.result().name()), price - purchase.balance());
        }, error -> {
            buying.remove(id);
            callback.accept(Outcome.FAILED, 0L);
        });
    }
}
