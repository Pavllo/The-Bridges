package com.mineplexbridges.generator;

import com.mineplexbridges.generator.arch.Flora;
import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.Canvas;
import com.mineplexbridges.generator.block.StatePalette;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Runs the full pipeline for one arena. The first team island is built completely and then turned around the centre,
 * so every team gets exactly the same terrain, caves, ore and trees.
 */
public final class MapGenerator {

    public static final String[] TEAM_COLORS = {"red", "blue", "green", "yellow"};
    private static final int MAX_ATTEMPTS = 6;

    private final BlockRegistry registry;
    private final MapValidator validator = new MapValidator();

    public MapGenerator(BlockRegistry registry) {
        this.registry = registry;
    }

    public ArenaMap generate(MapSpec spec, ArenaSize size, int teams, long seed) {
        return generate(spec, size, teams, seed, ResourceBudget.forSize(size), 0);
    }

    /**
     * Generates and validates a map. If a seed produces a layout that fails validation, derived seeds are tried;
     * the same input always takes the same route and gives the same map.
     */
    public ArenaMap generate(MapSpec spec, ArenaSize size, int teams, long seed, ResourceBudget budget, int bridgeWidth) {
        if (teams != 2 && teams != 4) {
            throw new IllegalArgumentException("Maps support 2 or 4 teams, not " + teams);
        }
        ArenaMap map = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            map = build(spec, size, teams, seed, attempt, budget, bridgeWidth);
            validator.validate(map);
            if (map.metadata().validated) {
                return map;
            }
        }
        return map;
    }

    private ArenaMap build(MapSpec spec, ArenaSize size, int teams, long seed, int attempt, ResourceBudget budget, int bridgeWidth) {
        long started = System.nanoTime();
        long effective = Noise.mix(seed * 31 + spec.id.hashCode()) + attempt * 0x9E3779B97F4A7C15L;
        Noise noise = new Noise(effective);
        SplittableRandom random = new SplittableRandom(effective);
        StructureGenerator arch = new StructureGenerator(spec.style, noise);
        TerrainGenerator terrain = new TerrainGenerator(spec, noise, size);

        int radius = size.islandRadius();
        int centerRadius = size.centerRadius();
        boolean water = spec.hazard == MapSpec.Hazard.WATER;
        Layout layout = size == ArenaSize.MEGA && spec.layout != Layout.STEPPING ? Layout.TWIN : spec.layout;
        if (teams == 2 && layout == Layout.RING) {
            layout = Layout.CROSS;
        }
        boolean diagonal = spec.layout == Layout.DIAGONAL && teams == 4;
        int gap = layout == Layout.STEPPING ? size.gap() * 2 : size.gap();
        double distance = radius + gap + centerRadius;
        int offsetX = diagonal ? (int) Math.round(distance * Math.sqrt(0.5)) : 0;
        int offsetZ = diagonal ? offsetX : (int) Math.round(distance);
        double fx = -offsetX / Math.hypot(offsetX, offsetZ);
        double fz = -offsetZ / Math.hypot(offsetX, offsetZ);
        int extent = Math.max(offsetX, offsetZ) + radius + 14;
        int minY = water ? terrain.floorY() - 1 : TerrainGenerator.BASE_Y - size.depth() - 24;

        StatePalette palette = new StatePalette(registry);
        BlockVolume volume = new BlockVolume(palette, -extent, minY, -extent, extent, 230, extent);
        Canvas world = new Canvas(volume);

        // ---- layout planning
        double[] gateAngles = switch (layout) {
            case TWIN -> new double[] {-30, 30};
            case PINWHEEL -> new double[] {32};
            default -> new double[] {0};
        };
        List<TerrainGenerator.Slot> slots = slots(spec, size, radius, fx, fz, gateAngles, layout == Layout.RING);
        List<String[]> links = new ArrayList<>();
        for (TerrainGenerator.Slot slot : slots) {
            if (!slot.name().equals("SPAWN")) {
                links.add(new String[] {slot.name(), "SPAWN"});
            }
        }
        HeightField field = terrain.shape(radius, spec.shape, spec.profile, fx, fz, slots, links, false, 0, 0);

        // ---- team island
        Canvas island = world.at(offsetX, 0, offsetZ);
        List<IslandContext.LootSpot> loot = new ArrayList<>();
        terrain.raise(island, field, radius);
        List<int[]> caves = terrain.caves(island, field, radius, random);
        terrain.ores(island, field, radius, budget, random);
        terrain.decorateCaves(island, field, radius);
        paintPaths(island, field, spec.style, noise);
        IslandContext context = new IslandContext(island, field, arch, random, size, radius, 47, false, loot);
        MapMetadata meta = new MapMetadata();
        camp(context, size);
        farm(context, spec, meta, offsetX, offsetZ);
        mineEntrances(context, size);
        spec.island.accept(context);
        plantTrees(context, spec, budget.logs());
        groundCover(context, spec);
        clearCorridors(island, field);
        stamp(volume, offsetX, offsetZ, radius + 10, teams);

        // ---- centre
        List<TerrainGenerator.Slot> centerSlots = new ArrayList<>();
        centerSlots.add(new TerrainGenerator.Slot("CORE", 0, 0, (int) Math.round(centerRadius * 0.42)));
        List<double[]> entries = new ArrayList<>();
        for (int g = 0; g < gateAngles.length; g++) {
            double angle = layout == Layout.PINWHEEL ? 32 : Math.toDegrees(Math.asin(Math.sin(Math.toRadians(gateAngles[g])) * radius / centerRadius * 0.8));
            double[] entry = polar(-fx, -fz, -angle, centerRadius * 0.84);
            entries.add(entry);
            for (int turn = 0; turn < 4; turn++) {
                int[] p = BridgePlanner.turn((int) Math.round(entry[0]), 0, (int) Math.round(entry[1]), turn);
                centerSlots.add(new TerrainGenerator.Slot("GATE" + g + "_" + turn, p[0], p[2], Math.max(3, centerRadius / 8)));
            }
        }
        List<String[]> centerLinks = new ArrayList<>();
        for (TerrainGenerator.Slot slot : centerSlots) {
            if (!slot.name().equals("CORE")) {
                centerLinks.add(new String[] {slot.name(), "CORE"});
            }
        }
        HeightField centerField = terrain.shape(centerRadius, spec.centerShape, spec.centerProfile, 0, -1, centerSlots, centerLinks, true, 0, 0);
        terrain.raise(world, centerField, centerRadius);
        paintPaths(world, centerField, spec.style, noise);
        IslandContext centerContext = new IslandContext(world, centerField, arch, random, size, centerRadius, 35, true, loot);
        spec.center.accept(centerContext);
        centerOre(centerContext, terrain, spec, size);
        centerContext.scatter(size == ArenaSize.DUEL ? 1 : 2, 3, 0.75, c -> Flora.tree(c.at(0, 1, 0), spec.trees.get(0), random));
        groundCover(centerContext, spec);
        clearCorridors(world, centerField);

        // ---- neutral islets
        List<Islet> islets = new ArrayList<>();
        int[] gateWorld = null;
        List<BridgePlan> canonical = new ArrayList<>();
        int width = bridgeWidth > 0 ? bridgeWidth : size == ArenaSize.MEGA ? 7 : 5;
        int turns = 4 / teams;
        if (layout == Layout.STEPPING) {
            HeightField.Pad gate = field.pad("GATE0");
            double[] entry = entries.get(0);
            int ix = (int) Math.round((gate.x() + offsetX + entry[0]) / 2);
            int iz = (int) Math.round((gate.z() + offsetZ + entry[1]) / 2);
            islets.add(new Islet(ix, iz, Math.max(6, radius / 6)));
        } else if (layout == Layout.RING) {
            HeightField.Pad flank = field.pad("GATER");
            int[] mirrored = BridgePlanner.turn(field.pad("GATEL").x() + offsetX, 0, field.pad("GATEL").z() + offsetZ, 3);
            islets.add(new Islet((flank.x() + offsetX + mirrored[0]) / 2, (flank.z() + offsetZ + mirrored[2]) / 2, Math.max(6, radius / 5)));
        }
        for (Islet islet : islets) {
            for (int team = 0; team < teams; team++) {
                int[] p = BridgePlanner.turn(islet.x, 0, islet.z, team * turns);
                islet(terrain, arch, spec, world.rotate(0).at(p[0], 0, p[2]).rotate(team * turns), islet, loot, layout == Layout.STEPPING, new SplittableRandom(effective + 7));
            }
        }

        // ---- sea and bridges
        if (water) {
            terrain.flood(volume, (x, z) -> {
                if (centerField.isLand(x, z)) {
                    return true;
                }
                for (int team = 0; team < teams; team++) {
                    int[] p = BridgePlanner.turn(x, 0, z, (4 - team * turns) % 4);
                    if (field.isLand(p[0] - offsetX, p[2] - offsetZ)) {
                        return true;
                    }
                    for (Islet islet : islets) {
                        if (islet.field != null && islet.field.isLand(p[0] - islet.x, p[2] - islet.z)) {
                            return true;
                        }
                    }
                }
                return false;
            });
        }
        for (int g = 0; g < gateAngles.length; g++) {
            HeightField.Pad gate = field.pad("GATE" + g);
            int[] from = {gate.x() + offsetX, gate.y(), gate.z() + offsetZ};
            HeightField.Pad entry = centerField.pad("GATE" + g + "_0");
            int[] to = {entry.x(), entry.y(), entry.z()};
            if (layout == Layout.STEPPING) {
                int[] middle = {islets.get(0).x, islets.get(0).y, islets.get(0).z};
                canonical.add(BridgePlanner.plan("main" + g + "a", 0, from, middle, width, spec.bridge, volume));
                canonical.add(BridgePlanner.plan("main" + g + "b", 0, to, middle, width, spec.bridge, volume));
            } else {
                canonical.add(BridgePlanner.plan("main" + g, 0, from, to, width, spec.bridge, volume));
            }
        }
        if (layout == Layout.RING) {
            Islet islet = islets.get(0);
            HeightField.Pad right = field.pad("GATER");
            HeightField.Pad left = field.pad("GATEL");
            canonical.add(BridgePlanner.plan("ringr", 0, new int[] {right.x() + offsetX, right.y(), right.z() + offsetZ},
                    new int[] {islet.x, islet.y, islet.z}, 3, spec.bridge, volume));
            int[] other = BridgePlanner.turn(islet.x, islet.y, islet.z, 1);
            canonical.add(BridgePlanner.plan("ringl", 0, new int[] {left.x() + offsetX, left.y(), left.z() + offsetZ}, other, 3, spec.bridge, volume));
        }

        // ---- metadata
        int ceiling = highest(volume, centerRadius);
        waitingLobby(world.at(0, ceiling + 14, 0), arch, spec.style);
        BlockConnector.connect(volume);
        List<BridgePlan> bridges = new ArrayList<>();
        for (int team = 0; team < teams; team++) {
            for (BridgePlan plan : canonical) {
                bridges.add(BridgePlanner.rotate(plan, plan.id() + "_" + TEAM_COLORS[team * turns], team, team * turns));
            }
        }
        bridges = connectBridges(volume, bridges);

        meta.id = spec.id;
        meta.displayName = spec.name;
        meta.theme = spec.theme;
        meta.category = spec.classic ? "CLASSIC" : "MODERN";
        meta.seed = seed;
        meta.layout = layout.name();
        meta.size = size.name();
        meta.hazard = spec.hazard.name();
        meta.teamCount = teams;
        meta.maxPlayers = size.playersPerTeam();
        meta.minY = minY;
        meta.voidY = minY - 6;
        meta.waterY = TerrainGenerator.SEA_LEVEL;
        meta.bounds = MapMetadata.Region.cuboid("bounds", -1, -extent, minY - 10, -extent, extent, 230, extent);
        meta.spectator = new MapMetadata.Point(0.5, ceiling + 6, 0.5, 0);
        meta.waiting = new MapMetadata.Point(0.5, ceiling + 15, 0.5, 0);
        meta.centralIsland = MapMetadata.Region.cylinder("center", -1, 0.5, 0.5, centerRadius + 5, minY - 10, 230);
        meta.protectedRegions.add(MapMetadata.Region.cylinder("waiting-lobby", -1, 0.5, 0.5, 12, ceiling + 12, 230));
        List<int[]> checkpoints = new ArrayList<>();
        HeightField.Pad spawn = field.pad("SPAWN");
        List<MapMetadata.Region> water0 = new ArrayList<>(meta.safeWater);
        List<MapMetadata.Animal> animals0 = new ArrayList<>(meta.animals);
        meta.safeWater.clear();
        meta.animals.clear();
        for (int team = 0; team < teams; team++) {
            int turn = team * turns;
            int[] c = BridgePlanner.turn(offsetX, 0, offsetZ, turn);
            meta.teamIslands.add(MapMetadata.Region.cylinder("island_" + TEAM_COLORS[turn], team, c[0] + 0.5, c[2] + 0.5, radius + 4, minY - 10, 230));
            List<MapMetadata.Point> points = new ArrayList<>();
            float yaw = (float) Math.toDegrees(Math.atan2(c[0], -c[2]));
            for (int i = 0; i < size.playersPerTeam(); i++) {
                double angle = i * 2.399963;
                double r = Math.min(spawn.radius() - 2.2, 0.9 * Math.sqrt(i));
                int sx = offsetX + spawn.x() + (int) Math.round(Math.cos(angle) * r);
                int sz = offsetZ + spawn.z() + (int) Math.round(Math.sin(angle) * r);
                int[] p = BridgePlanner.turn(sx, 0, sz, turn);
                points.add(new MapMetadata.Point(p[0] + 0.5, spawn.y() + 1, p[2] + 0.5, yaw));
            }
            meta.teamSpawns.put(team, points);
            for (int[] cave : caves) {
                checkpoints.add(withTeam(BridgePlanner.turn(cave[0] + offsetX, cave[1] + 1, cave[2] + offsetZ, turn), team, cave.length > 3));
            }
            for (HeightField.Pad pad : field.pads()) {
                if (pad.name().startsWith("GATE")) {
                    checkpoints.add(withTeam(BridgePlanner.turn(pad.x() + offsetX, pad.y() + 1, pad.z() + offsetZ, turn), team, false));
                }
            }
            for (MapMetadata.Region r : water0) {
                int[] a = BridgePlanner.turn(r.minX(), r.minY(), r.minZ(), turn);
                int[] b = BridgePlanner.turn(r.maxX(), r.maxY(), r.maxZ(), turn);
                meta.safeWater.add(MapMetadata.Region.cuboid(r.id() + "_" + team, team, a[0], a[1], a[2], b[0], b[1], b[2]));
            }
            for (MapMetadata.Animal animal : animals0) {
                int[] p = BridgePlanner.turn((int) Math.floor(animal.x()), 0, (int) Math.floor(animal.z()), turn);
                meta.animals.add(new MapMetadata.Animal(animal.type(), p[0] + 0.5, animal.y(), p[2] + 0.5));
            }
            meta.resources.put(team, count(volume, c[0], c[2], radius + 8));
            meta.islandArea.put(team, (int) field.landArea());
        }
        for (BridgePlan bridge : bridges) {
            meta.bridges.add(new MapMetadata.Bridge(bridge.id(), bridge.team(), bridge.width(), bridge.start(), bridge.end(), bridge.path(),
                    List.of(spec.bridge.deck(), spec.bridge.edge(), spec.bridge.rail()), bridge.blockCount(), bridge.length()));
        }
        for (IslandContext.LootSpot spot : loot) {
            meta.loot.add(new MapMetadata.Loot(spot.x(), spot.y(), spot.z(), spot.tier()));
        }
        return new ArenaMap(meta, volume, bridges, checkpoints, (System.nanoTime() - started) / 1_000_000);
    }

    private static int[] withTeam(int[] p, int team, boolean optional) {
        return new int[] {p[0], p[1], p[2], team, optional ? 1 : 0};
    }

    private static double[] polar(double fx, double fz, double degrees, double distance) {
        double a = Math.toRadians(degrees);
        double x = fx * Math.cos(a) - fz * Math.sin(a);
        double z = fz * Math.cos(a) + fx * Math.sin(a);
        return new double[] {x * distance, z * distance};
    }

    private static List<TerrainGenerator.Slot> slots(MapSpec spec, ArenaSize size, int radius, double fx, double fz, double[] gates, boolean ring) {
        Map<String, double[]> plan = new LinkedHashMap<>();
        plan.put("SPAWN", new double[] {180, 0.10});
        plan.put("MINE", new double[] {105, 0.58});
        plan.put("MINE2", new double[] {-150, 0.64});
        plan.put("LANDMARK", new double[] {-82, 0.54});
        plan.put("VILLAGE", new double[] {150, 0.58});
        plan.put("FARM", new double[] {52, 0.58});
        for (Map.Entry<String, double[]> entry : spec.slots.entrySet()) {
            plan.put(entry.getKey(), entry.getValue());
        }
        Map<String, Double> radii = Map.of("SPAWN", 0.17, "MINE", 0.09, "MINE2", 0.09, "LANDMARK", 0.23, "VILLAGE", 0.17, "FARM", 0.14);
        List<TerrainGenerator.Slot> slots = new ArrayList<>();
        plan.forEach((name, polar) -> {
            if (size == ArenaSize.DUEL && (name.equals("MINE2") || name.equals("VILLAGE"))) {
                return;
            }
            double[] p = polar(fx, fz, polar[0], polar[1] * radius);
            slots.add(new TerrainGenerator.Slot(name, p[0], p[1], Math.max(3, (int) Math.round(radii.get(name) * radius))));
        });
        int gateRadius = Math.max(3, (int) Math.round(radius * 0.12));
        for (int g = 0; g < gates.length; g++) {
            double[] p = polar(fx, fz, gates[g], radius * 0.86);
            slots.add(new TerrainGenerator.Slot("GATE" + g, p[0], p[1], gateRadius));
        }
        if (ring) {
            double[] r = polar(fx, fz, 62, radius * 0.86);
            double[] l = polar(fx, fz, -62, radius * 0.86);
            slots.add(new TerrainGenerator.Slot("GATER", r[0], r[1], gateRadius));
            slots.add(new TerrainGenerator.Slot("GATEL", l[0], l[1], gateRadius));
        }
        return slots;
    }

    private static final class Islet {
        private final int x;
        private final int z;
        private final int radius;
        private int y;
        private HeightField field;

        Islet(int x, int z, int radius) {
            this.x = x;
            this.z = z;
            this.radius = radius;
        }
    }

    private void islet(TerrainGenerator terrain, StructureGenerator arch, MapSpec spec, Canvas canvas, Islet islet,
                       List<IslandContext.LootSpot> loot, boolean withLoot, SplittableRandom random) {
        if (islet.field == null) {
            islet.field = terrain.shape(islet.radius, a -> 0.98, (x, z, d, n) -> 3 + n, 0, -1,
                    List.of(new TerrainGenerator.Slot("GATE", 0, 0, islet.radius - 2)), List.of(), true, 0, 0);
            islet.y = islet.field.pad("GATE").y();
        }
        terrain.raise(canvas, islet.field, islet.radius);
        Canvas top = canvas.at(0, islet.y, 0);
        for (int i = 0; i < 4; i++) {
            int r = islet.radius - 3;
            arch.lamp(top.rotate(i).at(r - 1, 0, r - 2), 3);
        }
        if (withLoot) {
            Canvas corner = top.at(-islet.radius + 3, 1, 1);
            corner.set(0, 0, 0, "chest[facing=east]");
            loot.add(new IslandContext.LootSpot(corner.worldX(0, 0), corner.worldY(0), corner.worldZ(0, 0), "uncommon"));
        }
    }

    // ---------------------------------------------------------------- shared gameplay furniture

    private static void paintPaths(Canvas canvas, HeightField field, Style style, Noise noise) {
        for (int x = -field.half(); x <= field.half(); x++) {
            for (int z = -field.half(); z <= field.half(); z++) {
                if (field.isPath(x, z) && field.isLand(x, z) && noise.hash(x, 11, z) < 0.88) {
                    canvas.set(x, field.height(x, z), z, style.path());
                }
            }
        }
    }

    /** Spawn plaza with the crafting stations every team starts with. */
    private static void camp(IslandContext ctx, ArenaSize size) {
        HeightField.Pad pad = ctx.slot("SPAWN");
        Canvas c = ctx.canvas().at(pad.x(), pad.y(), pad.z()).rotate(IslandContext.facingTurns(-ctx.slotDirectionX(), -ctx.slotDirectionZ()));
        Style s = ctx.style();
        int r = pad.radius();
        c.disc(0, 0, 0, r, s.floor());
        c.ring(0, 0, 0, r, 1, s.trim());
        c.disc(0, 0, 0, 1.2, "lime_concrete");
        int stations = Math.max(1, size.playersPerTeam() / 4);
        for (int i = 0; i < stations; i++) {
            c.set(-1 - i, 1, r - 1, "crafting_table");
            c.set(1 + i, 1, r - 1, "furnace[facing=north]");
        }
        c.set(0, 1, r - 1, s.trim());
        c.set(0, 2, r - 1, s.trim());
        c.set(0, 3, r - 1, "lime_banner[rotation=8]");
        for (int side = -1; side <= 1; side += 2) {
            c.set(side * (r - 1), 1, 0, s.trim());
            c.set(side * (r - 1), 2, 0, s.fence());
            c.set(side * (r - 1), 3, 0, s.lamp());
        }
    }

    private static void farm(IslandContext ctx, MapSpec spec, MapMetadata meta, int offsetX, int offsetZ) {
        HeightField.Pad pad = ctx.slot("FARM");
        Canvas c = ctx.canvas().at(pad.x(), pad.y(), pad.z());
        int r = Math.max(2, pad.radius() - 2);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                boolean rim = Math.abs(x) == r || Math.abs(z) == r;
                if (rim) {
                    c.set(x, 0, z, ctx.style().trim());
                } else if (x == 0) {
                    c.set(x, 0, z, "water");
                    c.set(x, -1, z, "clay");
                } else {
                    c.set(x, 0, z, "farmland[moisture=7]");
                    c.set(x, -1, z, "dirt");
                    c.set(x, 1, z, z % 2 == 0 ? spec.crop : "carrots[age=7]");
                }
            }
        }
        c.set(-r, 1, -r, "composter");
        c.set(r, 1, r, "hay_block");
        meta.safeWater.add(MapMetadata.Region.cuboid("farm", 0, offsetX + pad.x(), pad.y() - 1, offsetZ + pad.z() - r,
                offsetX + pad.x(), pad.y() + 1, offsetZ + pad.z() + r));
        int count = ctx.large() ? spec.animals.size() : Math.min(2, spec.animals.size());
        for (int i = 0; i < count; i++) {
            double angle = i * 2.4;
            int ax = pad.x() + (int) Math.round(Math.cos(angle) * (r + 1));
            int az = pad.z() + (int) Math.round(Math.sin(angle) * (r + 1));
            meta.animals.add(new MapMetadata.Animal(spec.animals.get(i), offsetX + ax + 0.5, ctx.ground(ax, az) + 1, offsetZ + az + 0.5));
        }
    }

    private static void mineEntrances(IslandContext ctx, ArenaSize size) {
        for (HeightField.Pad pad : ctx.field().pads()) {
            if (!pad.name().startsWith("MINE")) {
                continue;
            }
            Canvas c = ctx.canvas().at(pad.x(), pad.y(), pad.z());
            for (int corner = 0; corner < 4; corner++) {
                int x = (corner & 1) == 0 ? -3 : 3;
                int z = corner < 2 ? -3 : 3;
                c.foundation(x, 0, z, 8, ctx.style().wall());
                c.set(x, 1, z, ctx.style().fence());
                c.set(x, 2, z, ctx.style().fence());
                c.set(x, 3, z, ctx.style().fence());
                c.set(x, 4, z, ctx.style().trim());
            }
            if (size != ArenaSize.DUEL) {
                c.walls(-3, 4, -3, 3, 4, 3, ctx.style().trim());
                c.set(0, 4, 0, ctx.style().trim());
                c.fill(-2, 4, 0, 2, 4, 0, ctx.style().trim());
                c.set(0, 3, 0, StructureGenerator.hanging(ctx.style().lamp()));
            }
        }
    }

    private static void plantTrees(IslandContext ctx, MapSpec spec, int logTarget) {
        int[] logs = {0};
        for (int round = 0; round < 60 && logs[0] < logTarget; round++) {
            Flora.Tree kind = spec.trees.get(round % spec.trees.size());
            int clearance = round < 25 ? 3 : 2;
            ctx.scatter(1, clearance, 0.84, c -> logs[0] += Flora.tree(c.at(0, 1, 0), kind, ctx.random()));
        }
        // Wood is mandatory: small or very mountainous islands get stacked logs for whatever could not be grown.
        String log = Flora.woodFor(spec.trees);
        for (int guard = 0; guard < 40 && logs[0] < logTarget; guard++) {
            int placed = ctx.scatter(1, 1, 0.8, c -> {
                for (int i = 0; i < 6 && logs[0] < logTarget; i++) {
                    c.set(i % 3 - 1, 1 + i / 3, 0, log + "[axis=z]");
                    logs[0]++;
                }
            });
            if (placed == 0) {
                break;
            }
        }
    }

    private static void groundCover(IslandContext ctx, MapSpec spec) {
        HeightField field = ctx.field();
        Noise patches = new Noise(spec.id.hashCode());
        SplittableRandom random = new SplittableRandom(spec.id.hashCode() * 7L);
        for (int x = -field.half(); x <= field.half(); x++) {
            for (int z = -field.half(); z <= field.half(); z++) {
                if (!field.isLand(x, z) || field.isPath(x, z)) {
                    continue;
                }
                int y = field.height(x, z);
                Canvas c = ctx.canvas();
                if (!c.isAir(x, y + 1, z) || !c.get(x, y, z).name().equals(spec.style.surface().replaceAll("\\[.*", ""))) {
                    continue;
                }
                double patch = patches.at(x * 0.13, 0, z * 0.13);
                if (random.nextDouble() < spec.plantDensity * (1 + patch * 1.6) && !spec.plants.isEmpty()) {
                    int index = (int) Math.floor((patch + 1) / 2 * spec.plants.size() * 0.999);
                    String plant = random.nextInt(3) == 0 ? spec.plants.get(random.nextInt(spec.plants.size())) : spec.plants.get(index);
                    c.set(x, y + 1, z, plant);
                } else if (spec.snowCover) {
                    c.set(x, y + 1, z, "snow[layers=" + (patch > 0.35 ? 2 : 1) + "]");
                }
            }
        }
    }

    /** Keeps gates and paths walkable whatever the architects placed near them. */
    private static void clearCorridors(Canvas canvas, HeightField field) {
        for (int x = -field.half(); x <= field.half(); x++) {
            for (int z = -field.half(); z <= field.half(); z++) {
                boolean gate = false;
                for (HeightField.Pad pad : field.pads()) {
                    gate |= pad.name().startsWith("GATE") && Math.hypot(pad.x() - x, pad.z() - z) <= 2.5;
                }
                if (!field.isLand(x, z) || !gate && !field.isPath(x, z)) {
                    continue;
                }
                int y = field.height(x, z);
                for (int h = 1; h <= 3; h++) {
                    String name = canvas.get(x, y + h, z).name();
                    if (name.endsWith("_leaves") || name.endsWith("_log") || name.equals("vine") || name.endsWith("_grass") || name.equals("snow")) {
                        canvas.set(x, y + h, z, "air");
                    }
                }
            }
        }
    }

    private static void centerOre(IslandContext ctx, TerrainGenerator terrain, MapSpec spec, ArenaSize size) {
        int outcrops = size == ArenaSize.DUEL ? 1 : 2;
        int[] index = {0};
        ctx.scatter(outcrops, 2, 0.8, c -> {
            ctx.arch().boulder(c, 2.2, "stone", "andesite");
            String ore = index[0]++ < 4 ? "iron_ore" : "gold_ore";
            c.set(0, 2, 0, ore);
            c.set(1, 1, 1, ore);
            c.set(-1, 1, 0, "coal_ore");
            c.set(0, 1, -1, index[0] <= 4 ? "diamond_ore" : ore);
        });
    }

    /** Copies the finished island to every other team and swaps the lime placeholders for team colours. */
    private static void stamp(BlockVolume volume, int offsetX, int offsetZ, int radius, int teams) {
        StatePalette palette = volume.palette();
        List<int[]> blocks = new ArrayList<>();
        for (int x = offsetX - radius; x <= offsetX + radius; x++) {
            for (int z = offsetZ - radius; z <= offsetZ + radius; z++) {
                if (Math.hypot(x - offsetX, z - offsetZ) > radius) {
                    continue;
                }
                for (int y = volume.minY(); y <= volume.maxY(); y++) {
                    int id = volume.get(x, y, z);
                    if (id != 0) {
                        blocks.add(new int[] {x, y, z, id});
                    }
                }
            }
        }
        for (int team = teams - 1; team >= 0; team--) {
            int turn = team * (4 / teams);
            Map<Integer, Integer> mapped = new HashMap<>();
            String color = TEAM_COLORS[turn];
            for (int[] b : blocks) {
                int id = mapped.computeIfAbsent(b[3], key -> {
                    BlockState state = palette.state(palette.rotate(key, turn));
                    return palette.id(state.name().startsWith("lime_") ? state.rename(color + state.name().substring(4), palette.registry()) : state);
                });
                int[] p = BridgePlanner.turn(b[0], b[1], b[2], turn);
                volume.set(p[0], p[1], p[2], id);
            }
        }
    }

    private static int highest(BlockVolume volume, int radius) {
        for (int y = volume.maxY(); y > TerrainGenerator.BASE_Y; y--) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (volume.get(x, y, z) != 0) {
                        return y;
                    }
                }
            }
        }
        return TerrainGenerator.BASE_Y;
    }

    /** A glazed pavilion floating above the arena where players wait, vote and pick kits. */
    private static void waitingLobby(Canvas c, StructureGenerator arch, Style style) {
        c.disc(0, -1, 0, 8, style.wall());
        c.disc(0, 0, 0, 9.4, style.floor());
        c.ring(0, 0, 0, 9.4, 1, style.trim());
        c.ring(0, 0, 0, 5, 1, style.accent());
        for (int y = 1; y <= 4; y++) {
            c.ring(0, y, 0, 9.4, 1, "glass");
        }
        c.ring(0, 5, 0, 9.4, 1.6, style.trim());
        for (int i = 0; i < 4; i++) {
            Canvas side = c.rotate(i);
            side.fill(6, 1, 6, 6, 5, 6, style.pillar());
            side.set(6, 4, 5, StructureGenerator.hanging(style.lamp()));
        }
        arch.dome(c.at(0, 5, 0), 9, "glass", style.trim());
        c.set(0, 13, 0, style.glow());
    }

    private List<BridgePlan> connectBridges(BlockVolume volume, List<BridgePlan> bridges) {
        BlockVolume preview = volume.copy();
        StatePalette palette = volume.palette();
        for (BridgePlan bridge : bridges) {
            for (List<BridgePlan.Placed> slice : bridge.slices()) {
                for (BridgePlan.Placed p : slice) {
                    preview.set(p.x(), p.y(), p.z(), palette.id(p.state()));
                }
            }
        }
        BlockConnector.connect(preview);
        List<BridgePlan> result = new ArrayList<>();
        for (BridgePlan bridge : bridges) {
            List<List<BridgePlan.Placed>> slices = new ArrayList<>();
            for (List<BridgePlan.Placed> slice : bridge.slices()) {
                slices.add(slice.stream().map(p -> new BridgePlan.Placed(p.x(), p.y(), p.z(), preview.state(p.x(), p.y(), p.z()))).toList());
            }
            result.add(new BridgePlan(bridge.id(), bridge.team(), bridge.width(), bridge.start(), bridge.end(), bridge.path(), slices));
        }
        return result;
    }

    private static Map<String, Integer> count(BlockVolume volume, int cx, int cz, int radius) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ResourceBudget.Ore ore : ResourceBudget.Ore.values()) {
            counts.put(ore.name().toLowerCase(java.util.Locale.ROOT), 0);
        }
        counts.put("logs", 0);
        counts.put("food", 0);
        StatePalette palette = volume.palette();
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                if (Math.hypot(x - cx, z - cz) > radius) {
                    continue;
                }
                for (int y = volume.minY(); y <= volume.maxY(); y++) {
                    int id = volume.get(x, y, z);
                    if (id == 0) {
                        continue;
                    }
                    String name = palette.state(id).name();
                    if (name.endsWith("_ore")) {
                        String key = name.replace("deepslate_", "").replace("_ore", "");
                        counts.merge(key, 1, Integer::sum);
                    } else if (name.endsWith("_log") || name.endsWith("_stem") && !name.equals("mushroom_stem")) {
                        counts.merge("logs", 1, Integer::sum);
                    } else if (name.equals("wheat") || name.equals("carrots") || name.equals("potatoes") || name.equals("beetroots")
                            || name.equals("melon") || name.equals("pumpkin") || name.equals("sweet_berry_bush")) {
                        counts.merge("food", 1, Integer::sum);
                    }
                }
            }
        }
        return counts;
    }
}
