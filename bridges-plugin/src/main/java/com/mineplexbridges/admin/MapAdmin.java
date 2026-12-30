package com.mineplexbridges.admin;

import com.mineplexbridges.arena.ArenaManager;
import com.mineplexbridges.config.ArenaDefinition;
import com.mineplexbridges.config.ConfigManager;
import com.mineplexbridges.config.Ruleset;
import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.BridgePlan;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.MapTransform;
import com.mineplexbridges.generator.PreviewRenderer;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.cli.MapExporter;
import com.mineplexbridges.lobby.LobbyManager;
import com.mineplexbridges.localization.MessageService;
import com.mineplexbridges.maps.LoadedMap;
import com.mineplexbridges.maps.MapService;
import com.mineplexbridges.maps.StructurePaster;
import com.mineplexbridges.platform.SchedulerAdapter;
import com.mineplexbridges.utilities.SafeNames;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** Generating, checking, exporting and pasting maps on request of an administrator. */
public final class MapAdmin {

    public static final List<String> FORMATS = List.of("schem", "bmap", "yml", "preview", "report", "all");
    public static final List<String> VARIANTS = List.of("no_bridges", "with_bridges");

    private final ConfigManager config;
    private final MapService maps;
    private final StructurePaster paster;
    private final ArenaManager arenas;
    private final LobbyManager lobby;
    private final MessageService messages;
    private final SchedulerAdapter scheduler;
    private final AuditLog audit;
    private final Deque<String> generating = new ArrayDeque<>();
    private int total;

    public MapAdmin(ConfigManager config, MapService maps, StructurePaster paster, ArenaManager arenas, LobbyManager lobby, MessageService messages, SchedulerAdapter scheduler,
                    AuditLog audit) {
        this.config = config;
        this.maps = maps;
        this.paster = paster;
        this.arenas = arenas;
        this.lobby = lobby;
        this.messages = messages;
        this.scheduler = scheduler;
        this.audit = audit;
    }

    private MapService.Key key(String map) {
        Ruleset rules = config.get().modes().values().stream().filter(mode -> mode.teams > 2 && mode.id.equals("classic")).findFirst().orElse(config.get().defaultMode());
        return maps.key(map, rules);
    }

    public void list(CommandSender sender) {
        messages.send(sender, "admin.map.list-title", "count", maps.library().ids().size());
        for (String id : maps.library().ids()) {
            messages.send(sender, "admin.map.list-line", "map", id, "name", maps.displayName(id), "arenas",
                    arenas.all().stream().filter(a -> a.definition.maps.contains(id)).count());
        }
    }

    public void info(CommandSender sender, String map) {
        messages.send(sender, "admin.map.loading", "map", map);
        scheduler.sync(maps.get(key(map)), loaded -> {
            MapMetadata meta = loaded.meta();
            messages.send(sender, "admin.map.info", "map", meta.displayName, "seed", String.valueOf(meta.seed), "size", meta.size, "teams", meta.teamCount, "hazard", meta.hazard,
                    "blocks", loaded.map().blocks().countBlocks(), "bridges", meta.bridges.size(), "chests", meta.loot.size(),
                    "ores", meta.resources.isEmpty() ? "-" : String.valueOf(meta.resources.get(0)), "valid", com.mineplexbridges.localization.Text.of(meta.validated ? "word.yes" : "word.no"));
        }, error -> failed(sender, error));
    }

    private void failed(CommandSender sender, Throwable error) {
        Throwable cause = error.getCause() == null ? error : error.getCause();
        messages.send(sender, "admin.failed", "reason", String.valueOf(cause.getMessage()));
    }

    public void generate(CommandSender sender, String map, Long seed) {
        messages.send(sender, "admin.map.generating", "map", map);
        scheduler.sync(maps.regenerate(key(map), seed), loaded -> messages.send(sender, loaded.meta().validated ? "admin.map.generated" : "admin.map.generated-invalid", "map", map,
                "millis", loaded.map().generationMillis(), "problems", loaded.meta().errors.size()), error -> failed(sender, error));
    }

    public boolean generateAll(CommandSender sender) {
        if (!generating.isEmpty()) {
            return false;
        }
        generating.addAll(maps.library().ids());
        total = generating.size();
        next(sender);
        return true;
    }

    private void next(CommandSender sender) {
        String map = generating.peek();
        if (map == null) {
            messages.send(sender, "admin.map.all-done", "count", total);
            return;
        }
        scheduler.sync(maps.regenerate(key(map), null), loaded -> {
            if (map.equals(generating.peek())) {
                generating.poll();
                messages.send(sender, "admin.map.progress", "map", map, "done", total - generating.size(), "total", total);
                next(sender);
            }
        }, error -> {
            failed(sender, error);
            generating.poll();
            next(sender);
        });
    }

    /** Stops a running paste and everything that is waiting to be generated. */
    public boolean cancel() {
        boolean any = !generating.isEmpty();
        generating.clear();
        StructurePaster.Job job = paster.current();
        // Repairs of arenas between matches must not be interrupted by accident.
        if (job != null && job.owner().startsWith("paste:")) {
            job.cancel();
            any = true;
        }
        return any;
    }

    public void validate(CommandSender sender, String map) {
        messages.send(sender, "admin.map.loading", "map", map);
        scheduler.sync(maps.get(key(map)).thenApplyAsync(maps::validate), problems -> {
            messages.send(sender, problems.stream().allMatch(p -> p.startsWith("(warning)")) ? "admin.map.valid" : "admin.map.invalid", "map", map);
            problems.forEach(problem -> messages.send(sender, "admin.line", "text", problem));
        }, error -> failed(sender, error));
    }

    public void export(CommandSender sender, String map, String format) {
        List<String> formats = format.equals("all") ? FORMATS.subList(0, FORMATS.size() - 1) : List.of(format);
        messages.send(sender, "admin.map.loading", "map", map);
        scheduler.sync(maps.get(key(map)).thenApplyAsync(loaded -> {
            try {
                MapExporter.export(loaded.map(), config.folder().resolve("exports"), formats, "both");
                return true;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }), done -> messages.send(sender, "admin.map.exported", "map", map, "folder", "plugins/MineplexBridges/exports"), error -> failed(sender, error));
    }

    /** Writes the pictures and hands a player a map item with the view from above. */
    public void preview(CommandSender sender, String map) {
        messages.send(sender, "admin.map.loading", "map", map);
        scheduler.sync(maps.get(key(map)).thenApplyAsync(loaded -> {
            try {
                BlockVolume open = loaded.map().withBridges();
                MapExporter.preview(loaded.map(), open, config.folder().resolve("exports").resolve("previews"));
                BufferedImage top = PreviewRenderer.topDown(open, (int) loaded.meta().waiting.y() - 5, 1);
                BufferedImage small = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = small.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                double scale = Math.min(128.0 / top.getWidth(), 128.0 / top.getHeight());
                int w = (int) (top.getWidth() * scale);
                int h = (int) (top.getHeight() * scale);
                g.drawImage(top, (128 - w) / 2, (128 - h) / 2, w, h, null);
                g.dispose();
                return small;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }), image -> {
            messages.send(sender, "admin.map.previewed", "map", map, "folder", "plugins/MineplexBridges/exports/previews");
            if (sender instanceof Player player && player.isOnline()) {
                player.getInventory().addItem(mapItem(player, map, image));
            }
        }, error -> failed(sender, error));
    }

    private ItemStack mapItem(Player player, String map, BufferedImage image) {
        MapView view = Bukkit.createMap(player.getWorld());
        view.getRenderers().forEach(view::removeRenderer);
        view.addRenderer(new MapRenderer() {
            private boolean drawn;

            @Override
            public void render(MapView v, MapCanvas canvas, Player viewer) {
                if (!drawn) {
                    canvas.drawImage(0, 0, image);
                    drawn = true;
                }
            }
        });
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        item.editMeta(MapMeta.class, meta -> {
            meta.setMapView(view);
            meta.itemName(net.kyori.adventure.text.Component.text(maps.displayName(map)));
        });
        return item;
    }

    // ---------------------------------------------------------------- pasting

    /** What a paste would do: the area it replaces, or why it is impossible. */
    public record Plan(LoadedMap map, Location origin, String error) { }

    /**
     * Prepares a paste with the spawn height of the map at the player's feet and its centre at the player.
     *
     * @param lobbyMap the name is a lobby instead of an arena
     */
    public void plan(CommandSender sender, Location at, String map, boolean lobbyMap, boolean withBridges, int turns, java.util.function.Consumer<Plan> then) {
        messages.send(sender, "admin.map.loading", "map", map);
        var source = lobbyMap ? maps.lobby(map, config.get().lobby().getLong("lobby.seed", 1)) : maps.get(key(map));
        int minHeight = at.getWorld().getMinHeight();
        int maxHeight = at.getWorld().getMaxHeight();
        scheduler.sync(source.thenApplyAsync(loaded -> {
            ArenaMap original = loaded.map();
            MapMetadata meta = original.metadata();
            BlockVolume v = original.blocks();
            double ground = lobbyMap ? meta.waiting.y() : meta.teamSpawns.get(0).get(0).y();
            int dy = (int) (at.getBlockY() - ground);
            dy = Math.max(minHeight - v.minY(), Math.min(maxHeight - 1 - v.maxY(), dy));
            ArenaMap moved = MapTransform.apply(original, turns, at.getBlockX(), dy, at.getBlockZ());
            if (withBridges) {
                moved = new ArenaMap(moved.metadata(), moved.withBridges(), List.<BridgePlan>of(), moved.checkpoints(), moved.generationMillis());
            }
            BlockVolume placed = moved.blocks();
            String error = placed.minY() < minHeight || placed.maxY() >= maxHeight ? "height" : null;
            return new Plan(maps.wrap(moved), at, error);
        }), then, error -> failed(sender, error));
    }

    public void describe(CommandSender sender, Plan plan) {
        BlockVolume v = plan.map().map().blocks();
        messages.send(sender, plan.error() == null ? "admin.map.plan" : "admin.map.plan-height", "map", plan.map().meta().displayName, "world", plan.origin().getWorld().getName(),
                "from", v.minX() + " " + v.minY() + " " + v.minZ(), "to", v.maxX() + " " + v.maxY() + " " + v.maxZ(), "blocks", v.countBlocks());
    }

    /** Overwrites the area. An arena without bridges is registered under a free name and can be played on at once. */
    public void paste(CommandSender sender, Plan plan, boolean lobbyMap, boolean register) {
        MapMetadata meta = plan.map().meta();
        var world = plan.origin().getWorld();
        StructurePaster.Job job = paster.paste(world, plan.map(), true, "paste:" + meta.id);
        audit.write(sender, "paste " + meta.id + " at " + world.getName() + " " + plan.origin().getBlockX() + " " + plan.origin().getBlockY() + " " + plan.origin().getBlockZ());
        progress(sender, job, meta.displayName);
        scheduler.sync(job.done, finished -> {
            if (!Boolean.TRUE.equals(finished)) {
                messages.send(sender, "admin.map.paste-cancelled", "map", meta.displayName);
                return;
            }
            messages.send(sender, "admin.map.pasted", "map", meta.displayName, "blocks", job.changed());
            try {
                if (lobbyMap) {
                    lobby.usePasted(plan.map(), world);
                    messages.send(sender, "admin.lobby.used", "lobby", meta.displayName);
                } else if (register) {
                    register(sender, plan, world.getName());
                }
            } catch (IOException e) {
                failed(sender, e);
            }
        });
    }

    private void register(CommandSender sender, Plan plan, String world) {
        ArenaMap map = plan.map().map();
        String base = map.metadata().id;
        String id = base + "_1";
        for (int i = 2; arenas.get(id) != null || maps.isKnown(id); i++) {
            id = base + "_" + i;
        }
        String name = SafeNames.requireId(id);
        map.metadata().id = name;
        String mode = config.get().modes().values().stream().filter(m -> m.teams == map.metadata().teamCount && m.id.equals("classic")).map(m -> m.id).findFirst()
                .orElse(config.get().defaultMode().id);
        scheduler.sync(scheduler.async(() -> {
            try {
                maps.saveCustom(name, map);
                return true;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }), saved -> {
            try {
                arenas.create(name, mode, List.of(name), ArenaDefinition.Strategy.REGION, world);
                messages.send(sender, "admin.arena.created", "arena", name);
            } catch (IOException e) {
                failed(sender, e);
            }
        }, error -> failed(sender, error));
    }

    private void progress(CommandSender sender, StructurePaster.Job job, String name) {
        scheduler.later(20, () -> {
            if (!job.done.isDone()) {
                if (sender instanceof Player player) {
                    messages.actionBar(player, "admin.map.paste-progress", "map", name, "percent", (int) (job.progress() * 100));
                }
                progress(sender, job, name);
            }
        });
    }

    public Map<String, Integer> queue() {
        return Map.of("generate", generating.size(), "paste", paster.queued());
    }
}
