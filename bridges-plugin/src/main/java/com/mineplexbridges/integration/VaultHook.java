package com.mineplexbridges.integration;

import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Makes Bridge Coins the currency other plugins see. Vault asks synchronously, so only online players, whose balance
 * is cached, are supported; offline players are answered with an honest failure instead of a blocked server.
 */
@SuppressWarnings("deprecation")
public final class VaultHook extends AbstractEconomy {

    private final Plugin plugin;
    private final EconomyManager economy;
    private final PlayerProfileManager profiles;
    private final Supplier<String> currency;

    private VaultHook(Plugin plugin, EconomyManager economy, PlayerProfileManager profiles, Supplier<String> currency) {
        this.plugin = plugin;
        this.economy = economy;
        this.profiles = profiles;
        this.currency = currency;
    }

    public static void connect(Plugin plugin, EconomyManager economy, PlayerProfileManager profiles, Supplier<String> currency) {
        Bukkit.getServicesManager().register(Economy.class, new VaultHook(plugin, economy, profiles, currency), plugin, ServicePriority.High);
    }

    private PlayerProfile find(String name) {
        return profiles.online().stream().filter(profile -> profile.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    @Override
    public boolean isEnabled() {
        return economy.isEnabled();
    }

    @Override
    public String getName() {
        return "MineplexBridges";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return 0;
    }

    @Override
    public String format(double amount) {
        return (long) amount + " " + currency.get();
    }

    @Override
    public String currencyNamePlural() {
        return currency.get();
    }

    @Override
    public String currencyNameSingular() {
        return currency.get();
    }

    @Override
    public boolean hasAccount(String player) {
        return find(player) != null;
    }

    @Override
    public boolean hasAccount(String player, String world) {
        return hasAccount(player);
    }

    @Override
    public double getBalance(String player) {
        PlayerProfile profile = find(player);
        return profile == null ? 0 : profile.coins();
    }

    @Override
    public double getBalance(String player, String world) {
        return getBalance(player);
    }

    @Override
    public boolean has(String player, double amount) {
        return amount >= 0 && getBalance(player) >= amount;
    }

    @Override
    public boolean has(String player, String world, double amount) {
        return has(player, amount);
    }

    private EconomyResponse change(String name, double amount, boolean add) {
        PlayerProfile profile = find(name);
        if (profile == null) {
            return new EconomyResponse(0, 0, ResponseType.FAILURE, "The player is not online");
        }
        long whole = (long) amount;
        if (amount < 0 || whole != amount || !Bukkit.isPrimaryThread()) {
            return new EconomyResponse(0, profile.coins(), ResponseType.FAILURE, "Only whole positive amounts on the main thread");
        }
        if (!add && (economy.isBuying(profile.id()) || profile.coins() < whole)) {
            return new EconomyResponse(0, profile.coins(), ResponseType.FAILURE, "Not enough coins");
        }
        if (whole == 0) {
            return new EconomyResponse(0, profile.coins(), ResponseType.SUCCESS, null);
        }
        long signed = add ? whole : -whole;
        // Show the new balance at once, so a second withdrawal in the same tick cannot spend it again.
        // The database decides in the end; its answer replaces this value.
        profile.coins(profile.coins() + signed);
        long expected = profile.coins();
        economy.change(profile.id(), signed, "vault", "vault:" + UUID.randomUUID()).thenAccept(balance -> {
            if (balance.isEmpty()) {
                Bukkit.getScheduler().runTask(plugin, () -> economy.update(profile.id(), profile.coins() - signed));
            }
        });
        return new EconomyResponse(whole, expected, ResponseType.SUCCESS, null);
    }

    @Override
    public EconomyResponse withdrawPlayer(String player, double amount) {
        return change(player, amount, false);
    }

    @Override
    public EconomyResponse withdrawPlayer(String player, String world, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String player, double amount) {
        return change(player, amount, true);
    }

    @Override
    public EconomyResponse depositPlayer(String player, String world, double amount) {
        return depositPlayer(player, amount);
    }

    private static EconomyResponse noBanks() {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks are not supported");
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return noBanks();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String player) {
        return noBanks();
    }

    @Override
    public EconomyResponse isBankMember(String name, String player) {
        return noBanks();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }

    @Override
    public boolean createPlayerAccount(String player) {
        return hasAccount(player);
    }

    @Override
    public boolean createPlayerAccount(String player, String world) {
        return hasAccount(player);
    }
}
