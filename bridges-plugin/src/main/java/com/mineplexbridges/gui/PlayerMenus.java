package com.mineplexbridges.gui;

import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.arena.GameTeam;
import com.mineplexbridges.arena.Participant;
import com.mineplexbridges.config.AbilityDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.CosmeticDefinition;
import com.mineplexbridges.config.KitDefinition;
import com.mineplexbridges.config.ProgressDefinition;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.cosmetics.CosmeticManager;
import com.mineplexbridges.economy.EconomyManager;
import com.mineplexbridges.economy.RewardManager;
import com.mineplexbridges.game.Effects;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.kits.KitManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.matchmaking.MatchmakingManager;
import com.mineplexbridges.player.PlayerProfile;
import com.mineplexbridges.player.PlayerProfileManager;
import com.mineplexbridges.progression.ProgressManager;
import com.mineplexbridges.spectator.SpectatorManager;
import com.mineplexbridges.statistics.LeaderboardService;
import com.mineplexbridges.statistics.Stat;
import com.mineplexbridges.storage.PlayerRepository;
import com.mineplexbridges.team.TeamManager;
import com.mineplexbridges.utilities.Formats;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Every menu ordinary players use. */
public final class PlayerMenus {

    public record Services(ConfigManager config, MessageService messages, GUIManager gui, ArenaManager arenas, GameManager games, MatchmakingManager matchmaking,
                           KitManager kits, CosmeticManager cosmetics, EconomyManager economy, PlayerProfileManager profiles, ProgressManager progress,
                           LeaderboardService leaderboards, RewardManager rewards, TeamManager teams, SpectatorManager spectators, MapService maps, Effects effects,
                           Consumer<Player> languageChanged) { }

    private final Services s;
    private final MessageService messages;
    private final GUIManager gui;

    public PlayerMenus(Services services) {
        this.s = services;
        this.messages = services.messages();
        this.gui = services.gui();
    }

    private PlayerProfile profile(Player player) {
        return s.profiles().get(player);
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- playing

    public void main(Player player) {
        Menu menu = gui.create(player, "main", 6);
        PlayerProfile profile = profile(player);
        menu.set(13, gui.icon(player, "quick_play", "gui.main.quick-play"), c -> quickPlay(player));
        menu.set(20, gui.icon(player, "play", "gui.main.modes"), c -> modes(player));
        menu.set(21, gui.icon(player, "arenas", "gui.main.arenas"), c -> arenas(player, 0));
        menu.set(22, gui.icon(player, "kits", "gui.main.kits"), c -> kits(player, 0));
        menu.set(23, gui.icon(player, "shop", "gui.main.shop", "coins", profile.coins()), c -> shop(player));
        menu.set(24, gui.icon(player, "cosmetics", "gui.main.cosmetics"), c -> cosmetics(player));
        menu.set(29, gui.head(player, player.getUniqueId(), "gui.main.profile", "level", s.config().get().levels().level(profile.experience())), c -> profile(player, profile));
        menu.set(30, gui.icon(player, "leaderboards", "gui.main.leaderboards"), c -> leaderboards(player));
        menu.set(31, gui.icon(player, "quests", "gui.main.quests"), c -> quests(player, "DAILY"));
        menu.set(32, gui.icon(player, "achievements", "gui.main.achievements"), c -> achievements(player, 0));
        menu.set(33, gui.icon(player, "settings", "gui.main.settings"), c -> settings(player));
        menu.set(40, gui.icon(player, "SPYGLASS", "gui.main.spectate", "count", s.games().watchable().size()), c -> spectate(player, 0));
        gui.back(player, menu, null);
        gui.open(player, menu);
    }

    public void quickPlay(Player player) {
        player.closeInventory();
        s.matchmaking().play(player, null);
    }

    public void modes(Player player) {
        Menu menu = gui.create(player, "modes", 5);
        List<Ruleset> modes = s.config().get().modes().values().stream().filter(m -> m.enabled).toList();
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 10, 11, 12, 13, 14, 15, 16};
        menu.set(13, gui.icon(player, "quick_play", "gui.main.quick-play"), c -> quickPlay(player));
        for (int i = 0; i < Math.min(slots.length, modes.size()); i++) {
            Ruleset mode = modes.get(i);
            List<ArenaInstance> arenas = s.arenas().all().stream().filter(a -> a.rules().id.equals(mode.id) && a.definition.enabled).toList();
            menu.set(slots[i], gui.iconWithStatus(player, mode.id, "gui.modes.entry", arenas.isEmpty() ? "gui.modes.closed" : "gui.modes.join", "mode", Text.of("mode." + mode.id + ".name"),
                    "text", Text.of("mode." + mode.id + ".text"), "teams", mode.teams, "size", mode.playersPerTeam, "time", Formats.clock(mode.preparation),
                    "players", arenas.stream().mapToInt(a -> a.participants().size()).sum()), arenas.isEmpty() ? null : c -> {
                        player.closeInventory();
                        s.matchmaking().play(player, mode.id);
                    });
        }
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    public void arenas(Player player, int page) {
        Menu menu = gui.create(player, "arenas", 6);
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (ArenaInstance arena : s.arenas().all()) {
            if (!arena.definition.enabled) {
                continue;
            }
            String map = arena.stage() == null ? null : arena.meta().id;
            boolean joinable = arena.isJoinable();
            boolean watchable = GameManager.isWatchable(arena);
            String status = joinable ? "gui.arenas.join" : watchable ? "gui.arenas.watch" : "gui.arenas.closed";
            ItemStack item = gui.iconWithStatus(player, map == null ? "locked" : s.maps().icon(map), "gui.arenas.entry", status, "arena", arena.id(),
                    "mode", Text.of("mode." + arena.rules().id + ".name"), "map", map == null ? "-" : s.maps().displayName(map), "players", arena.participants().size(),
                    "max", arena.rules().maximumPlayers(), "state", Text.of("state." + lower(arena.state())));
            entries.add(new GUIManager.Entry(item, joinable || watchable ? () -> {
                player.closeInventory();
                if (arena.isJoinable()) {
                    s.matchmaking().join(player, arena);
                } else {
                    s.matchmaking().spectate(player, arena);
                }
            } : null));
        }
        gui.page(player, menu, entries, page, next -> arenas(player, next));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    /** Every match that is being played right now, also those with bots or started by an administrator. */
    public void spectate(Player player, int page) {
        if (s.arenas().fighter(player) != null) {
            messages.send(player, "error.not-now");
            return;
        }
        Menu menu = gui.create(player, "spectate", 6);
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (ArenaInstance arena : s.games().watchable()) {
            boolean here = s.arenas().of(player) == arena;
            ItemStack item = gui.iconWithStatus(player, s.maps().icon(arena.meta().id), "gui.spectate.entry", here ? "gui.spectate.here" : "gui.spectate.watch", "arena", arena.id(),
                    "mode", Text.of("mode." + arena.rules().id + ".name"), "map", arena.meta().displayName, "alive", arena.alive().size(), "total", arena.participants().size(),
                    "state", Text.of("state." + lower(arena.state())), "time", Formats.clock(GameManager.remaining(arena)), "spectators", arena.spectators().size());
            entries.add(new GUIManager.Entry(gui.selected(item, here), here ? null : () -> {
                player.closeInventory();
                s.matchmaking().spectate(player, arena);
            }));
        }
        gui.page(player, menu, entries, page, next -> spectate(player, next));
        if (entries.isEmpty()) {
            menu.set(22, gui.icon(player, "locked", "gui.spectate.none"), null);
        }
        gui.back(player, menu, s.arenas().of(player) == null ? () -> main(player) : null);
        gui.open(player, menu);
    }

    public void teams(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        Participant participant = arena == null ? null : arena.participant(player.getUniqueId());
        if (participant == null || !arena.state().isJoinable()) {
            messages.send(player, "error.not-now");
            return;
        }
        Menu menu = gui.create(player, "teams", 4);
        int[] slots = arena.rules().teams <= 2 ? new int[] {11, 15} : new int[] {10, 12, 14, 16, 19, 21, 23, 25};
        for (GameTeam team : arena.teams()) {
            boolean chosen = participant.chosenTeam != null && participant.chosenTeam == team.index;
            ItemStack item = gui.iconWithStatus(player, team.color.dye() + "_WOOL", "gui.teams.entry", chosen ? "gui.teams.chosen" : "gui.teams.choose", "team", team.display(),
                    "players", s.teams().chosen(arena, team.index), "max", arena.rules().playersPerTeam);
            menu.set(slots[team.index], gui.selected(item, chosen), c -> {
                if (s.teams().choose(arena, participant, chosen ? null : team.index)) {
                    if (!chosen) {
                        s.cosmetics().teamSelected(player);
                        messages.send(player, "game.team-chosen", "team", team.display());
                    }
                    teams(player);
                } else {
                    messages.send(player, "error.team-full");
                }
            });
        }
        menu.set(22, gui.icon(player, "ENDER_PEARL", "gui.teams.random"), c -> {
            s.teams().choose(arena, participant, null);
            player.closeInventory();
        });
        gui.back(player, menu, null);
        gui.open(player, menu);
    }

    public void vote(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena == null || arena.participant(player.getUniqueId()) == null || !arena.state().isJoinable() || !s.games().canVote(arena)) {
            messages.send(player, "error.not-now");
            return;
        }
        Menu menu = gui.create(player, "vote", 4);
        List<String> maps = s.arenas().usableMaps(arena);
        for (int i = 0; i < Math.min(7, maps.size()); i++) {
            String map = maps.get(i);
            boolean chosen = map.equals(arena.votes().get(player.getUniqueId()));
            long votes = arena.votes().values().stream().filter(map::equals).count();
            menu.set(10 + i, gui.selected(gui.iconWithStatus(player, s.maps().icon(map), "gui.vote.entry", chosen ? "gui.vote.chosen" : "gui.vote.choose", "map", s.maps().displayName(map),
                    "votes", votes), chosen), c -> {
                        if (s.games().vote(player, arena, map)) {
                            messages.send(player, "game.voted", "map", s.maps().displayName(map));
                            vote(player);
                        } else {
                            player.closeInventory();
                        }
                    });
        }
        gui.back(player, menu, null);
        gui.open(player, menu);
    }

    public void teleporter(Player player, int page) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena == null || !s.spectators().isSpectating(player)) {
            return;
        }
        Menu menu = gui.create(player, "teleporter", 6);
        List<GUIManager.Entry> entries = new ArrayList<>();
        List<Participant> targets = new ArrayList<>(s.spectators().targets(arena));
        targets.sort(java.util.Comparator.comparingInt(p -> p.team));
        for (Participant target : targets) {
            Object[] values = {"player", target.name, "team", arena.team(target).display(), "health", (int) Math.ceil(s.spectators().body(target).getHealth()),
                "kills", target.stat(Stat.KILLS)};
            entries.add(new GUIManager.Entry(target.bot ? gui.icon(player, "ZOMBIE_HEAD", "gui.teleporter.entry", values)
                    : gui.head(player, target.id, "gui.teleporter.entry", values), () -> {
                        player.closeInventory();
                        s.spectators().teleport(player, target);
                    }));
        }
        gui.page(player, menu, entries, page, next -> teleporter(player, next));
        gui.back(player, menu, null);
        gui.open(player, menu);
    }

    /** During a match its current standing, afterwards the player's last result. */
    public void match(Player player) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena != null && arena.state().isPlaying()) {
            Menu menu = gui.create(player, "match", 4);
            int slot = arena.teams().size() <= 2 ? 11 : 10;
            for (GameTeam team : arena.teams()) {
                menu.set(slot, gui.icon(player, team.color.dye() + "_WOOL", "gui.match.team", "team", team.display(), "alive", team.alive(), "total", team.members.size(),
                        "kills", team.kills()));
                slot += arena.teams().size() <= 2 ? 4 : 2;
            }
            menu.set(22, gui.icon(player, "CLOCK", "gui.match.info", "map", arena.meta().displayName, "state", Text.of("state." + lower(arena.state())),
                    "time", Formats.clock(GameManager.remaining(arena))));
            gui.back(player, menu, null);
            gui.open(player, menu);
            return;
        }
        RewardManager.Result r = s.rewards().lastResult(player.getUniqueId());
        if (r == null) {
            messages.send(player, "error.no-result");
            return;
        }
        Menu menu = gui.create(player, "results", 5);
        menu.set(11, gui.icon(player, r.won() ? "GOLDEN_HELMET" : "IRON_HELMET", "gui.results.match", "winner", r.winner(), "map", r.map(), "mode", Text.of("mode." + r.mode() + ".name"),
                "time", Formats.clock(r.seconds())));
        menu.set(13, gui.icon(player, "IRON_SWORD", "gui.results.stats", "kills", r.kills(), "assists", r.assists(), "deaths", r.deaths(), "damage", r.damage(), "ores", r.ores()));
        menu.set(15, gui.icon(player, "shop", "gui.results.reward", "coins", r.coins(), "xp", r.experience()));
        List<Component> ranking = new ArrayList<>(messages.list(player, "gui.results.ranking.lore"));
        int rank = 1;
        for (RewardManager.Line line : r.ranking().stream().limit(5).toList()) {
            ranking.addAll(messages.list(player, "gui.results.ranking-line", "rank", rank++, "player", line.player(), "kills", line.kills()));
        }
        menu.set(31, gui.icon(player, "leaderboards", messages.get(player, "gui.results.ranking.name"), ranking));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    // ---------------------------------------------------------------- kits and shop

    public void shop(Player player) {
        Menu menu = gui.create(player, "shop", 4);
        long coins = profile(player).coins();
        menu.set(11, gui.icon(player, "kits", "gui.shop.kits"), c -> kits(player, 0));
        menu.set(13, gui.icon(player, "shop", "gui.shop.balance", "coins", coins));
        menu.set(15, gui.icon(player, "cosmetics", "gui.shop.cosmetics"), c -> cosmetics(player));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    /** In a waiting arena only the kits of its mode, elsewhere all. */
    public void kits(Player player, int page) {
        ArenaInstance arena = s.arenas().of(player);
        if (arena != null && !arena.state().isJoinable()) {
            messages.send(player, "error.not-now");
            return;
        }
        Menu menu = gui.create(player, "kits", 6);
        PlayerProfile profile = profile(player);
        String current = arena != null ? arena.participant(player.getUniqueId()).kit : profile.selectedKit();
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (KitDefinition kit : s.kits().available(arena == null ? null : arena.rules())) {
            boolean owned = s.kits().owns(player, kit);
            boolean chosen = kit.id.equals(current);
            entries.add(new GUIManager.Entry(gui.selected(gui.icon(player, kit.icon, messages.get(player, "gui.kits.entry.name", "kit", name(kit)), kitLore(player, kit,
                    chosen ? "gui.kits.chosen" : owned ? "gui.kits.owned" : kit.price < 0 ? "gui.kits.permission" : "gui.kits.locked")), chosen), () -> preview(player, kit)));
        }
        gui.page(player, menu, entries, page, next -> kits(player, next));
        gui.back(player, menu, arena == null ? () -> main(player) : null);
        gui.open(player, menu);
    }

    private static Text name(KitDefinition kit) {
        return Text.of("kit." + kit.id + ".name");
    }

    private List<Component> kitLore(Player player, KitDefinition kit, String status) {
        List<Component> lore = new ArrayList<>(messages.list(player, "gui.kits.entry.lore", "category", Text.of("kit-category." + kit.category.toLowerCase(Locale.ROOT)),
                "text", Text.of("kit." + kit.id + ".text")));
        for (AbilityDefinition ability : s.kits().abilities(kit.id)) {
            if (ability.trigger.isActive()) {
                lore.addAll(messages.list(player, "gui.kits.ability", "ability", Text.of("ability." + ability.id + ".name"), "seconds", (int) ability.cooldown));
            }
        }
        if (kit.price > 0 && !s.kits().owns(player, kit)) {
            lore.addAll(messages.list(player, kit.rentHours > 0 ? "gui.kits.rent" : "gui.kits.price", "price", kit.price, "hours", kit.rentHours));
        }
        lore.addAll(messages.list(player, status));
        return lore;
    }

    private void preview(Player player, KitDefinition kit) {
        Menu menu = gui.create(player, "kit", 6, "kit", name(kit));
        int slot = 10;
        for (ItemStack item : s.kits().startingItems(kit)) {
            if (slot <= 16) {
                menu.set(slot++, item);
            }
        }
        slot = 19;
        for (AbilityDefinition ability : s.kits().abilities(kit.id)) {
            String icon = ability.item.isBlank() || ability.item.startsWith("*") ? kit.icon : ability.item;
            menu.set(slot++, gui.icon(player, icon, ability.trigger.isActive() ? "gui.kit.active" : "gui.kit.passive", "ability", Text.of("ability." + ability.id + ".name"),
                    "text", Text.of("ability." + ability.id + ".text"), "trigger", Text.of("trigger." + lower(ability.trigger)), "seconds", (int) ability.cooldown));
        }
        ArenaInstance arena = s.arenas().of(player);
        if (s.kits().owns(player, kit)) {
            menu.set(40, gui.icon(player, "confirm", "gui.kit.select"), c -> {
                boolean done = s.kits().select(player, kit, s.arenas().of(player));
                messages.send(player, done ? "kit.selected" : "error.kit-unavailable", "kit", name(kit));
                player.closeInventory();
            });
        } else if (kit.price > 0) {
            menu.set(40, gui.icon(player, "shop", "gui.kit.buy", "price", kit.price), c -> confirm(player, name(kit), kit.price, () -> s.economy().buyKit(player, kit,
                    (outcome, missing) -> bought(player, outcome, missing, name(kit), kit.price, () -> {
                        s.kits().select(player, kit, s.arenas().of(player));
                        kits(player, 0);
                    })), () -> preview(player, kit)));
        } else {
            menu.set(40, gui.icon(player, "locked", "gui.kit.no-permission"));
        }
        gui.back(player, menu, arena == null || arena.state().isJoinable() ? () -> kits(player, 0) : null);
        gui.open(player, menu);
    }

    private void confirm(Player player, Text item, long price, Runnable yes, Runnable no) {
        Menu menu = gui.create(player, "confirm", 3);
        menu.set(13, gui.icon(player, "shop", "gui.confirm.item", "item", item, "price", price, "coins", profile(player).coins()));
        boolean[] used = {false};
        menu.set(11, gui.icon(player, "confirm", "gui.confirm.yes", "price", price), c -> {
            if (!used[0]) {
                used[0] = true;
                yes.run();
            }
        });
        menu.set(15, gui.icon(player, "cancel", "gui.confirm.no"), c -> no.run());
        gui.open(player, menu);
    }

    private void bought(Player player, EconomyManager.Outcome outcome, long missing, Text item, long price, Runnable success) {
        if (!player.isOnline()) {
            return;
        }
        switch (outcome) {
            case SUCCESS -> {
                messages.send(player, "economy.purchase", "item", item, "price", price);
                s.effects().sound(player, "entity.player.levelup", 0.7f, 1.4f);
                success.run();
            }
            case INSUFFICIENT -> {
                messages.send(player, "economy.insufficient", "amount", missing);
                s.effects().sound(player, "entity.villager.no", 0.7f, 1);
                player.closeInventory();
            }
            case ALREADY_OWNED -> {
                messages.send(player, "economy.already-owned", "item", item);
                success.run();
            }
            case BUSY -> { }
            case DISABLED, FAILED -> {
                messages.send(player, "error.purchase-failed");
                player.closeInventory();
            }
        }
    }

    public void cosmetics(Player player) {
        Menu menu = gui.create(player, "cosmetics", 4);
        int[] slots = {10, 11, 12, 13, 14, 15, 16};
        String[] icons = {"IRON_SWORD", "FIREWORK_ROCKET", "BLAZE_POWDER", "NOTE_BLOCK", "NAME_TAG", "GOLDEN_HELMET", "FIREWORK_STAR"};
        CosmeticDefinition.Category[] categories = CosmeticDefinition.Category.values();
        for (int i = 0; i < categories.length; i++) {
            CosmeticDefinition.Category category = categories[i];
            CosmeticDefinition selected = s.cosmetics().selected(player, category);
            menu.set(slots[i], gui.icon(player, icons[i], "gui.cosmetics.category", "category", Text.of("cosmetic-category." + lower(category)),
                    "selected", selected == null ? Text.of("gui.none") : Text.of("cosmetic." + selected.id()), "count", s.cosmetics().all(category).size()),
                    c -> cosmetics(player, category));
        }
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    private void cosmetics(Player player, CosmeticDefinition.Category category) {
        Menu menu = gui.create(player, "cosmetic", 5, "category", Text.of("cosmetic-category." + lower(category)));
        List<CosmeticDefinition> all = s.cosmetics().all(category);
        for (int i = 0; i < Math.min(14, all.size()); i++) {
            CosmeticDefinition cosmetic = all.get(i);
            Text name = Text.of("cosmetic." + cosmetic.id());
            boolean owned = s.cosmetics().owns(player, cosmetic);
            boolean chosen = cosmetic.equals(s.cosmetics().selected(player, category));
            String status = chosen ? "gui.cosmetic.chosen" : owned ? "gui.cosmetic.owned" : "gui.cosmetic.locked";
            menu.set((i < 7 ? 10 : 12) + i, gui.selected(gui.iconWithStatus(player, cosmetic.icon(), "gui.cosmetic.entry", status, "cosmetic", name,
                    "category", Text.of("cosmetic-category." + lower(category)), "price", cosmetic.price()), chosen), c -> {
                        if (owned) {
                            boolean on = s.cosmetics().toggle(player, cosmetic);
                            messages.send(player, on ? "cosmetics.selected" : "cosmetics.removed", "cosmetic", name);
                            cosmetics(player, category);
                        } else {
                            confirm(player, name, cosmetic.price(), () -> s.economy().buyCosmetic(player, cosmetic, (outcome, missing) -> bought(player, outcome, missing, name,
                                    cosmetic.price(), () -> cosmetics(player, category))), () -> cosmetics(player, category));
                        }
                    });
        }
        gui.back(player, menu, () -> cosmetics(player));
        gui.open(player, menu);
    }

    // ---------------------------------------------------------------- progress

    /** Also used for other players' statistics. */
    public void profile(Player viewer, PlayerProfile profile) {
        Menu menu = gui.create(viewer, "profile", 4);
        var levels = s.config().get().levels();
        menu.set(11, gui.head(viewer, profile.id(), "gui.profile.player", "player", profile.name(), "level", levels.level(profile.experience()),
                "progress", (int) (levels.progress(profile.experience()) * 100), "coins", profile.coins()));
        menu.set(13, gui.icon(viewer, "statistics", "gui.profile.statistics", "wins", profile.stat(Stat.WINS), "kills", profile.stat(Stat.KILLS),
                "kd", Formats.ratio(messages.language(viewer), profile.stat(Stat.KILLS), profile.stat(Stat.DEATHS))), c -> statistics(viewer, profile));
        boolean self = profile.id().equals(viewer.getUniqueId());
        if (s.progress().isSeasonEnabled()) {
            long xp = s.progress().seasonExperience(profile);
            menu.set(15, gui.icon(viewer, "EXPERIENCE_BOTTLE", "gui.profile.season", "level", s.progress().seasonLevel(xp), "xp", xp));
        } else if (self) {
            menu.set(15, gui.icon(viewer, "achievements", "gui.main.achievements"), c -> achievements(viewer, 0));
        }
        gui.back(viewer, menu, () -> main(viewer));
        gui.open(viewer, menu);
    }

    public void statistics(Player viewer, PlayerProfile profile) {
        Menu menu = gui.create(viewer, "statistics", 5);
        String language = messages.language(viewer);
        long matches = profile.stat(Stat.MATCHES);
        menu.set(11, gui.icon(viewer, "IRON_SWORD", "gui.statistics.combat", "kills", profile.stat(Stat.KILLS), "deaths", profile.stat(Stat.DEATHS), "assists", profile.stat(Stat.ASSISTS),
                "kd", Formats.ratio(language, profile.stat(Stat.KILLS), profile.stat(Stat.DEATHS))));
        menu.set(13, gui.icon(viewer, "GOLDEN_HELMET", "gui.statistics.matches", "matches", matches, "wins", profile.stat(Stat.WINS), "losses", profile.stat(Stat.LOSSES),
                "rate", matches == 0 ? 0 : Math.round(100.0 * profile.stat(Stat.WINS) / matches)));
        menu.set(15, gui.icon(viewer, "IRON_PICKAXE", "gui.statistics.mining", "mined", profile.stat(Stat.BLOCKS_MINED), "ores", profile.stat(Stat.ORES_MINED),
                "placed", profile.stat(Stat.BLOCKS_PLACED)));
        menu.set(30, gui.icon(viewer, "SHIELD", "gui.statistics.damage", "dealt", profile.stat(Stat.DAMAGE_DEALT), "received", profile.stat(Stat.DAMAGE_RECEIVED)));
        menu.set(32, gui.icon(viewer, "CLOCK", "gui.statistics.other", "bridges", profile.stat(Stat.BRIDGES_CROSSED), "hours", profile.stat(Stat.PLAYTIME) / 3600,
                "minutes", profile.stat(Stat.PLAYTIME) % 3600 / 60));
        gui.back(viewer, menu, () -> profile(viewer, profile));
        gui.open(viewer, menu);
    }

    public void leaderboards(Player player) {
        Menu menu = gui.create(player, "leaderboards", 4);
        String[] icons = {"GOLDEN_HELMET", "IRON_SWORD", "EXPERIENCE_BOTTLE", "EMERALD", "SHIELD", "IRON_ORE", "STONE_BRICKS", "CLOCK"};
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 22};
        for (int i = 0; i < LeaderboardService.CATEGORIES.size(); i++) {
            String category = LeaderboardService.CATEGORIES.get(i);
            List<Component> lore = new ArrayList<>(messages.list(player, "gui.leaderboards.entry.lore"));
            lore.addAll(ranking(player, category, 10));
            menu.set(slots[i], gui.icon(player, icons[i], messages.get(player, "gui.leaderboards.entry.name", "category", Text.of("category." + category)), lore));
        }
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    public List<Component> ranking(org.bukkit.command.CommandSender viewer, String category, int limit) {
        List<Component> lines = new ArrayList<>();
        int rank = 1;
        for (PlayerRepository.Ranked entry : s.leaderboards().top(category).stream().limit(limit).toList()) {
            long value = category.equals("playtime") ? entry.value() / 3600 : entry.value();
            lines.addAll(messages.list(viewer, "leaderboard.line", "rank", rank++, "player", entry.name(), "value", value));
        }
        return lines.isEmpty() ? messages.list(viewer, "leaderboard.empty") : lines;
    }

    public void quests(Player player, String period) {
        boolean daily = period.equals("DAILY");
        Menu menu = gui.create(player, daily ? "quests-daily" : "quests-weekly", 4);
        PlayerProfile profile = profile(player);
        List<ProgressDefinition> quests = s.progress().quests(period);
        for (int i = 0; i < Math.min(7, quests.size()); i++) {
            ProgressDefinition quest = quests.get(i);
            PlayerProfile.QuestProgress progress = s.progress().progress(profile, quest);
            boolean ready = !progress.claimed() && progress.progress() >= quest.target();
            String status = progress.claimed() ? "gui.quests.claimed" : ready ? "gui.quests.claim" : "gui.quests.open";
            menu.set(10 + i, gui.selected(gui.iconWithStatus(player, quest.icon(), "gui.quests.entry", status, "quest", Text.of("quest." + quest.id()),
                    "period", Text.of("gui.quests." + (daily ? "daily" : "weekly")), "progress", progress.progress(), "target", quest.target(), "reward", quest.reward()), ready),
                    ready ? c -> s.progress().claim(player, profile, quest, ok -> {
                        if (player.isOnline() && gui.isOpen(player, menu.id)) {
                            quests(player, period);
                        }
                    }) : null);
        }
        menu.set(22, gui.icon(player, "CLOCK", daily ? "gui.quests.to-weekly" : "gui.quests.to-daily"), c -> quests(player, daily ? "WEEKLY" : "DAILY"));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    public void achievements(Player player, int page) {
        Menu menu = gui.create(player, "achievements", 6);
        PlayerProfile profile = profile(player);
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (ProgressDefinition achievement : s.config().get().achievements().values()) {
            boolean done = profile.achievements().contains(achievement.id());
            entries.add(new GUIManager.Entry(gui.selected(gui.iconWithStatus(player, achievement.icon(), "gui.achievements.entry", done ? "gui.achievements.done" : "gui.achievements.open",
                    "achievement", Text.of("achievement." + achievement.id()), "progress", Math.min(achievement.target(), profile.stat(achievement.stat())),
                    "target", achievement.target(), "reward", achievement.reward()), done), null));
        }
        gui.page(player, menu, entries, page, next -> achievements(player, next));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    // ---------------------------------------------------------------- settings

    public void language(Player player) {
        Menu menu = gui.create(player, "language", 3);
        String current = messages.language(player);
        int slot = 11;
        for (String language : MessageService.LANGUAGES) {
            boolean chosen = language.equals(current);
            menu.set(slot, gui.selected(gui.iconWithStatus(player, "language", "gui.language." + language, chosen ? "gui.language.chosen" : "gui.language.choose"), chosen), c -> {
                setLanguage(player, language);
                language(player);
            });
            slot += 4;
        }
        gui.back(player, menu, () -> settings(player));
        gui.open(player, menu);
    }

    public void setLanguage(Player player, String language) {
        profile(player).language(language);
        messages.send(player, "settings.language");
        s.languageChanged().accept(player);
    }

    public void settings(Player player) {
        Menu menu = gui.create(player, "settings", 4);
        String[][] toggles = {{"scoreboard", "OAK_SIGN"}, {"particles", "BLAZE_POWDER"}, {"sounds", "NOTE_BLOCK"}, {"chat", "WRITABLE_BOOK"}};
        PlayerProfile profile = profile(player);
        int slot = 10;
        for (String[] toggle : toggles) {
            boolean on = !profile.setting(toggle[0], "on").equals("off");
            menu.set(slot++, gui.selected(gui.iconWithStatus(player, toggle[1], "gui.settings." + toggle[0], on ? "gui.settings.on" : "gui.settings.off"), on), c -> {
                profile.putSetting(toggle[0], on ? "off" : "on");
                settings(player);
            });
        }
        menu.set(16, gui.icon(player, "language", "gui.settings.language"), c -> language(player));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }
}
