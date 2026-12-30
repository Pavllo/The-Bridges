package com.mineplexbridges.command;

import com.mineplexbridges.admin.ArenaEditor;
import com.mineplexbridges.admin.AuditLog;
import com.mineplexbridges.arena.ArenaInstance;
import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.game.GameManager;
import com.mineplexbridges.game.GameState;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.platform.SchedulerAdapter;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.List;

/** What administrators can do with one arena, shared by the command and the menu. */
public final class ArenaActions {

    public static final List<String> NAMES = List.of("enable", "disable", "reset", "start", "stop", "teleport");

    private final ArenaManager arenas;
    private final GameManager games;
    private final ArenaEditor editor;
    private final MapService maps;
    private final MessageService messages;
    private final SchedulerAdapter scheduler;
    private final AuditLog audit;

    public ArenaActions(ArenaManager arenas, GameManager games, ArenaEditor editor, MapService maps, MessageService messages, SchedulerAdapter scheduler, AuditLog audit) {
        this.arenas = arenas;
        this.games = games;
        this.editor = editor;
        this.maps = maps;
        this.messages = messages;
        this.scheduler = scheduler;
        this.audit = audit;
    }

    public void run(CommandSender sender, String action, ArenaInstance arena) {
        audit.write(sender, "arena " + action + " " + arena.id());
        try {
            switch (action) {
                case "enable" -> enable(sender, arena);
                case "disable" -> disable(sender, arena);
                case "reset" -> {
                    if (arena.state() == GameState.RESETTING || arena.isLoadingStage()) {
                        messages.send(sender, "admin.arena.busy", "arena", arena.id());
                        return;
                    }
                    games.reset(arena);
                    messages.send(sender, "admin.arena.reset", "arena", arena.id());
                }
                case "start" -> messages.send(sender, games.forceStart(arena) ? "admin.arena.started" : "admin.arena.not-startable", "arena", arena.id());
                case "dropbridges" -> messages.send(sender, games.dropBridges(arena) ? "admin.arena.bridges-dropped" : "admin.arena.bridges-impossible", "arena", arena.id());
                case "stop" -> {
                    if (arena.state() == GameState.WAITING || arena.state() == GameState.RESETTING) {
                        messages.send(sender, "admin.arena.not-running", "arena", arena.id());
                        return;
                    }
                    games.reset(arena);
                    messages.send(sender, "admin.arena.stopped", "arena", arena.id());
                }
                case "teleport" -> {
                    if (sender instanceof Player player && arena.stage() != null) {
                        player.teleport(arena.stage().at(arena.meta().spectator));
                        player.setGameMode(GameMode.SPECTATOR);
                    } else {
                        messages.send(sender, "admin.arena.busy", "arena", arena.id());
                    }
                }
                default -> throw new IllegalArgumentException(action);
            }
        } catch (ArenaEditor.SetupException e) {
            messages.send(sender, e.key, e.args);
        } catch (IOException e) {
            messages.send(sender, "admin.failed", "reason", e.getMessage());
        }
    }

    private void enable(CommandSender sender, ArenaInstance arena) throws IOException, ArenaEditor.SetupException {
        if (arena.definition.enabled) {
            messages.send(sender, "admin.arena.enabled", "arena", arena.id());
            return;
        }
        if (arena.definition.strategy == ArenaDefinition.Strategy.REGION && editor.hasSetup(arena)) {
            messages.send(sender, "admin.arena.recording", "arena", arena.id());
            scheduler.sync(editor.record(arena), problems -> {
                if (!problems.isEmpty()) {
                    messages.send(sender, "admin.arena.invalid", "arena", arena.id());
                    problems.forEach(problem -> messages.send(sender, "admin.line", "text", problem));
                    return;
                }
                maps.forget(arena.id());
                if (!arena.definition.maps.contains(arena.id())) {
                    arena.definition.maps.clear();
                    arena.definition.maps.add(arena.id());
                }
                open(sender, arena);
            }, error -> messages.send(sender, "admin.failed", "reason", String.valueOf(error.getMessage())));
            return;
        }
        if (arenas.usableMaps(arena).isEmpty()) {
            messages.send(sender, "admin.arena.no-map", "arena", arena.id());
            return;
        }
        open(sender, arena);
    }

    private void open(CommandSender sender, ArenaInstance arena) {
        try {
            arena.definition.enabled = true;
            arenas.save(arena.definition);
            arenas.open(arena);
            messages.send(sender, "admin.arena.enabled", "arena", arena.id());
        } catch (IOException e) {
            messages.send(sender, "admin.failed", "reason", e.getMessage());
        }
    }

    private void disable(CommandSender sender, ArenaInstance arena) throws IOException {
        arena.definition.enabled = false;
        arenas.save(arena.definition);
        if (arena.state() != GameState.RESETTING) {
            games.reset(arena);
        }
        messages.send(sender, "admin.arena.disabled", "arena", arena.id());
    }

    /** Closes the arena, sends everybody out and removes it. */
    public void delete(CommandSender sender, ArenaInstance arena) {
        audit.write(sender, "arena delete " + arena.id());
        try {
            disable(sender, arena);
            arenas.delete(arena);
            messages.send(sender, "admin.arena.deleted", "arena", arena.id());
        } catch (IOException e) {
            messages.send(sender, "admin.failed", "reason", e.getMessage());
        }
    }
}
