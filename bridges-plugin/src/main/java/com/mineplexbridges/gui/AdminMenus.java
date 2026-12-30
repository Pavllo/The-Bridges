package com.mineplexbridges.gui;

import com.mineplexbridges.bots.BotManager;
import com.mineplexbridges.admin.AuditLog;
import com.mineplexbridges.admin.MapAdmin;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.command.ArenaActions;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.localization.Text;
import com.mineplexbridges.maps.MapService;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Arena manager and map generator for administrators. Every action checks its permission again when clicked. */
public final class AdminMenus {

    private final GUIManager gui;
    private final MessageService messages;
    private final ArenaManager arenas;
    private final ArenaActions actions;
    private final MapService maps;
    private final MapAdmin mapAdmin;
    private final BotManager bots;
    private final AuditLog audit;

    public AdminMenus(GUIManager gui, MessageService messages, ArenaManager arenas, ArenaActions actions, MapService maps, MapAdmin mapAdmin, BotManager bots, AuditLog audit) {
        this.gui = gui;
        this.messages = messages;
        this.arenas = arenas;
        this.actions = actions;
        this.maps = maps;
        this.mapAdmin = mapAdmin;
        this.bots = bots;
        this.audit = audit;
    }

    private void guarded(Player player, String permission, Runnable action) {
        if (player.hasPermission(permission)) {
            action.run();
        } else {
            messages.send(player, "error.no-permission");
        }
    }

    public void main(Player player) {
        Menu menu = gui.create(player, "admin", 3);
        menu.set(11, gui.icon(player, "arenas", "gui.admin.arenas", "count", arenas.all().size()), c -> guarded(player, "bridges.admin.arena", () -> arenas(player, 0)));
        menu.set(15, gui.icon(player, "generate", "gui.admin.maps", "count", maps.library().ids().size()), c -> guarded(player, "bridges.admin.map", () -> maps(player, 0)));
        gui.back(player, menu, null);
        gui.open(player, menu);
    }

    public void arenas(Player player, int page) {
        Menu menu = gui.create(player, "admin-arenas", 6);
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (ArenaInstance arena : arenas.all()) {
            String icon = !arena.definition.enabled ? "RED_WOOL" : arena.stage() == null ? "YELLOW_WOOL" : arena.state().isPlaying() ? "ORANGE_WOOL" : "LIME_WOOL";
            entries.add(new GUIManager.Entry(gui.icon(player, icon, "gui.admin.arena", "arena", arena.id(), "mode", Text.of("mode." + arena.rules().id + ".name"),
                    "state", state(arena), "players", arena.participants().size()), () -> arena(player, arena)));
        }
        gui.page(player, menu, entries, page, next -> arenas(player, next));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    private static Text state(ArenaInstance arena) {
        return Text.of("state." + (!arena.definition.enabled ? "disabled" : arena.stage() == null ? "loading" : arena.state().name().toLowerCase(Locale.ROOT)));
    }

    private void arena(Player player, ArenaInstance arena) {
        Menu menu = gui.create(player, "admin-arena", 4, "arena", arena.id());
        String[][] buttons = {{arena.definition.enabled ? "disable" : "enable", arena.definition.enabled ? "RED_DYE" : "LIME_DYE"}, {"start", "CLOCK"}, {"stop", "BARRIER"},
            {"reset", "RECOVERY_COMPASS"}, {"teleport", "ENDER_PEARL"}};
        for (int i = 0; i < buttons.length; i++) {
            String action = buttons[i][0];
            menu.set(11 + i, gui.icon(player, buttons[i][1], "gui.admin." + action), c -> guarded(player, "bridges.admin.arena", () -> {
                actions.run(player, action, arena);
                if (action.equals("teleport")) {
                    player.closeInventory();
                } else {
                    arena(player, arena);
                }
            }));
        }
        menu.set(20, gui.icon(player, "ZOMBIE_HEAD", "gui.admin.bots"), c -> guarded(player, "bridges.admin.bots", () -> {
            int count = bots.add(arena, Integer.MAX_VALUE, BotManager.Level.EASY);
            if (count == 0) {
                messages.send(player, "admin.bots.impossible", "arena", arena.id());
            } else {
                audit.write(player, "bot fill " + count + " " + arena.id());
                bots.announce(arena, "admin.bots.added", count);
            }
            arena(player, arena);
        }));
        menu.set(24, gui.icon(player, "IRON_CHAIN", "gui.admin.dropbridges"), c -> guarded(player, "bridges.admin.match", () -> {
            actions.run(player, "dropbridges", arena);
            arena(player, arena);
        }));
        menu.set(22, gui.icon(player, "arenas", "gui.admin.arena-info", "mode", Text.of("mode." + arena.rules().id + ".name"), "state", state(arena),
                "players", arena.participants().size(), "map", arena.stage() == null ? "-" : arena.meta().displayName, "maps", arena.definition.maps.size()));
        gui.back(player, menu, () -> arenas(player, 0));
        gui.open(player, menu);
    }

    public void maps(Player player, int page) {
        Menu menu = gui.create(player, "admin-maps", 6);
        List<GUIManager.Entry> entries = new ArrayList<>();
        for (String map : maps.library().ids()) {
            entries.add(new GUIManager.Entry(gui.icon(player, maps.icon(map), "gui.admin.map", "map", maps.displayName(map)), () -> map(player, map)));
        }
        gui.page(player, menu, entries, page, next -> maps(player, next));
        gui.back(player, menu, () -> main(player));
        gui.open(player, menu);
    }

    private void map(Player player, String map) {
        Menu menu = gui.create(player, "admin-map", 3, "map", maps.displayName(map));
        menu.set(10, gui.icon(player, "generate", "gui.admin.generate"), c -> work(player, () -> {
            audit.write(player, "generate " + map);
            mapAdmin.generate(player, map, null);
        }));
        menu.set(12, gui.icon(player, "SPYGLASS", "gui.admin.validate"), c -> work(player, () -> mapAdmin.validate(player, map)));
        menu.set(14, gui.icon(player, "MAP", "gui.admin.preview"), c -> work(player, () -> mapAdmin.preview(player, map)));
        menu.set(16, gui.icon(player, "CHEST", "gui.admin.export"), c -> work(player, () -> mapAdmin.export(player, map, "all")));
        gui.back(player, menu, () -> maps(player, 0));
        gui.open(player, menu);
    }

    private void work(Player player, Runnable action) {
        guarded(player, "bridges.admin.map", () -> {
            player.closeInventory();
            action.run();
        });
    }
}
