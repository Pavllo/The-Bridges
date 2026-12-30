package com.mineplexbridges.generator;

import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.Canvas;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/** Shapes land, digs caves and distributes ore. Works purely on block volumes. */
public final class TerrainGenerator {

    public static final int BASE_Y = 64;
    public static final int SEA_LEVEL = 62;

    private static final Set<String> NATURAL_ROCK = Set.of("stone", "andesite", "granite", "diorite", "tuff", "deepslate", "blackstone",
            "basalt", "end_stone", "calcite", "netherrack", "smooth_basalt", "packed_ice", "packed_mud");

    private final MapSpec spec;
    private final Noise noise;
    private final ArenaSize size;
    private final int floorY;

    public TerrainGenerator(MapSpec spec, Noise noise, ArenaSize size) {
        this.spec = spec;
        this.noise = noise;
        this.size = size;
        this.floorY = SEA_LEVEL - size.depth();
    }

    public int floorY() {
        return floorY;
    }

    /** A named flat spot relative to a landmass centre. */
    public record Slot(String name, double x, double z, int radius) { }

    /**
     * @param fx direction of the arena centre seen from this landmass
     * @param links pairs of slot names connected by graded paths
     */
    public HeightField shape(int radius, MapSpec.Shape shape, MapSpec.Profile profile, double fx, double fz, List<Slot> slots,
                             List<String[]> links, boolean fourfold, double offsetX, double offsetZ) {
        HeightField field = new HeightField(radius + 9);
        int half = field.half();
        double[][] raw = new double[2 * half + 1][2 * half + 1];
        double[][] distances = new double[2 * half + 1][2 * half + 1];
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                double forward = x * fx + z * fz;
                double right = -x * fz + z * fx;
                double angle = Math.atan2(right, forward);
                double edge = fourfold ? foldedEdge(shape, x, z) : shape.radius(angle);
                double wobble = fourfold ? foldedNoise(x, z, 0.07) : noise.fractal((x + offsetX) * 0.07, (z + offsetZ) * 0.07, 2);
                double d = Math.sqrt(x * x + z * z) / (radius * Math.min(1, edge * (1 + wobble * 0.07)));
                double n = fourfold ? foldedNoise(x, z, 0.055) : noise.fractal((x + offsetX) * 0.055 + 90, (z + offsetZ) * 0.055, 3);
                double h = profile.height(right / radius, -forward / radius, d, n);
                double falloff = d < 0.8 ? 1 : Math.max(0, (1 - d) / 0.2);
                double shore = spec.hazard == MapSpec.Hazard.WATER ? 0 : 2;
                raw[x + half][z + half] = shore + (h - shore) * Math.pow(falloff, 0.6);
                distances[x + half][z + half] = d;
            }
        }
        for (Slot slot : slots) {
            int px = (int) Math.round(slot.x());
            int pz = (int) Math.round(slot.z());
            double sum = 0;
            int count = 0;
            for (int x = -slot.radius(); x <= slot.radius(); x += 2) {
                for (int z = -slot.radius(); z <= slot.radius(); z += 2) {
                    if (Math.abs(px + x) <= half && Math.abs(pz + z) <= half) {
                        sum += raw[px + x + half][pz + z + half];
                        count++;
                    }
                }
            }
            int y = Math.max(2, (int) Math.round(sum / Math.max(1, count)));
            if (slot.name().startsWith("GATE")) {
                y = Math.max(2, Math.min(y, 4));
            }
            field.pads().add(new HeightField.Pad(slot.name(), px, pz, slot.radius(), y));
        }
        limitSlopes(field, links);
        for (HeightField.Pad pad : field.pads()) {
            blendPad(raw, distances, half, pad);
        }
        for (String[] link : links) {
            gradePath(field, raw, distances, half, field.pad(link[0]), field.pad(link[1]));
        }
        List<HeightField.Pad> absolute = new ArrayList<>();
        for (HeightField.Pad pad : field.pads()) {
            absolute.add(new HeightField.Pad(pad.name(), pad.x(), pad.z(), pad.radius(), BASE_Y + pad.y()));
            field.reserve(pad.x(), pad.z(), pad.radius() + 1);
        }
        field.pads().clear();
        field.pads().addAll(absolute);
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                boolean land = distances[x + half][z + half] <= 1;
                field.set(x, z, BASE_Y + (int) Math.round(land ? Math.max(1, raw[x + half][z + half]) : 0), land);
            }
        }
        return field;
    }

    private static double foldedEdge(MapSpec.Shape shape, int x, int z) {
        double angle = Math.atan2(z, x);
        return (shape.radius(angle) + shape.radius(angle + Math.PI / 2) + shape.radius(angle + Math.PI) + shape.radius(angle - Math.PI / 2)) / 4;
    }

    private double foldedNoise(int x, int z, double scale) {
        double sum = 0;
        for (int i = 0; i < 4; i++) {
            sum += noise.fractal(x * scale + 400, z * scale + 400, 2);
            int nx = -z;
            z = x;
            x = nx;
        }
        return sum / 2;
    }

    private static void limitSlopes(HeightField field, List<String[]> links) {
        for (int pass = 0; pass < 6; pass++) {
            for (String[] link : links) {
                HeightField.Pad a = field.pad(link[0]);
                HeightField.Pad b = field.pad(link[1]);
                double free = Math.hypot(a.x() - b.x(), a.z() - b.z()) - a.radius() - b.radius();
                int allowed = (int) Math.max(1, free * 0.7);
                if (Math.abs(a.y() - b.y()) > allowed) {
                    int target = a.y() > b.y() ? b.y() + allowed : b.y() - allowed;
                    HeightField.Pad fixed = new HeightField.Pad(a.name(), a.x(), a.z(), a.radius(), Math.max(2, target));
                    field.pads().set(field.pads().indexOf(a), fixed);
                }
            }
        }
    }

    private static void blendPad(double[][] raw, double[][] distances, int half, HeightField.Pad pad) {
        int blend = 7;
        for (int dx = -pad.radius() - blend; dx <= pad.radius() + blend; dx++) {
            for (int dz = -pad.radius() - blend; dz <= pad.radius() + blend; dz++) {
                int x = pad.x() + dx + half;
                int z = pad.z() + dz + half;
                if (x < 0 || z < 0 || x > 2 * half || z > 2 * half) {
                    continue;
                }
                double d = Math.sqrt(dx * dx + dz * dz) - pad.radius();
                if (d <= 0.5) {
                    raw[x][z] = pad.y();
                    distances[x][z] = Math.min(distances[x][z], 0.99);
                } else if (d < blend) {
                    double t = d / blend;
                    raw[x][z] = pad.y() + (raw[x][z] - pad.y()) * t * t * (3 - 2 * t);
                }
            }
        }
    }

    private static void gradePath(HeightField field, double[][] raw, double[][] distances, int half, HeightField.Pad a, HeightField.Pad b) {
        double length = Math.hypot(b.x() - a.x(), b.z() - a.z());
        double ux = (b.x() - a.x()) / length;
        double uz = (b.z() - a.z()) / length;
        double free = Math.max(1, length - a.radius() - b.radius());
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                double along = (x - a.x()) * ux + (z - a.z()) * uz;
                double across = Math.abs(-(x - a.x()) * uz + (z - a.z()) * ux);
                if (along < 0 || along > length || across > 6) {
                    continue;
                }
                double t = Math.max(0, Math.min(1, (along - a.radius()) / free));
                double level = Math.round(a.y() + (b.y() - a.y()) * t);
                if (across <= 1.6) {
                    raw[x + half][z + half] = level;
                    distances[x + half][z + half] = Math.min(distances[x + half][z + half], 0.98);
                    if (along > a.radius() - 1 && along < length - b.radius() + 1) {
                        field.markPath(x, z);
                    }
                } else if (!insidePad(field, x, z)) {
                    double w = (across - 1.6) / 4.4;
                    raw[x + half][z + half] = level + (raw[x + half][z + half] - level) * w * w;
                }
            }
        }
    }

    private static boolean insidePad(HeightField field, int x, int z) {
        for (HeightField.Pad pad : field.pads()) {
            if (Math.hypot(x - pad.x(), z - pad.z()) <= pad.radius() + 0.5) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- solid ground

    public int bottom(int x, int z, int radius) {
        if (spec.hazard == MapSpec.Hazard.WATER) {
            return floorY;
        }
        double d = Math.min(1, Math.hypot(x, z) / radius);
        double rough = noise.fractal(x * 0.11 + 700, z * 0.11 + 300, 2);
        double depth = radius < 14 ? radius * 1.1 : size.depth() + 5;
        return BASE_Y - 1 - (int) Math.round(4 + depth * Math.pow(1 - d * d, 0.55) * (1 + 0.16 * rough) + 3 * Math.max(0, rough));
    }

    public void raise(Canvas canvas, HeightField field, int radius) {
        Style style = spec.style;
        int half = field.half();
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                if (!field.isLand(x, z)) {
                    if (spec.hazard == MapSpec.Hazard.WATER) {
                        slope(canvas, field, x, z);
                    }
                    continue;
                }
                int top = field.height(x, z);
                int bottom = bottom(x, z, radius);
                int drop = 0;
                for (int d = 0; d < 4; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                    int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    drop = Math.max(drop, field.isLand(nx, nz) ? top - field.height(nx, nz) : 0);
                }
                boolean cliff = drop >= 3;
                for (int y = bottom; y <= top; y++) {
                    canvas.set(x, y, z, ground(canvas, style, x, y, z, top, bottom, cliff));
                }
                if (spec.hazard == MapSpec.Hazard.WATER) {
                    canvas.set(x, floorY - 1, z, "bedrock");
                }
            }
        }
    }

    private String ground(Canvas canvas, Style style, int x, int y, int z, int top, int bottom, boolean cliff) {
        int depth = top - y;
        int wx = canvas.worldX(x, z);
        int wz = canvas.worldZ(x, z);
        if (!spec.strata.isEmpty() && y > BASE_Y - 8 && (depth > 0 || cliff)) {
            int layer = Math.floorDiv(y + (int) Math.round(noise.at(wx * 0.04, 5, wz * 0.04) * 1.5), 2);
            return spec.strata.get(Math.floorMod(layer, spec.strata.size()));
        }
        if (depth == 0 && !cliff) {
            return spec.hazard == MapSpec.Hazard.WATER && y <= BASE_Y + 1 ? style.shore() : style.surface();
        }
        if (depth <= 3 && !cliff) {
            return style.soil();
        }
        if (!style.rock().equals("stone")) {
            return noise.at(wx * 0.12, y * 0.12, wz * 0.12) > 0.35 ? "stone" : style.rock();
        }
        double relative = (y - bottom) / (double) Math.max(1, BASE_Y - bottom);
        if (relative + noise.at(wx * 0.2, y * 0.2, wz * 0.2) * 0.08 < 0.38) {
            return "deepslate";
        }
        double patch = noise.at(wx * 0.09 + 50, y * 0.12, wz * 0.09);
        return patch > 0.5 ? "andesite" : patch < -0.55 ? "granite" : "stone";
    }

    private void slope(Canvas canvas, HeightField field, int x, int z) {
        int nearest = 99;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                if (field.isLand(x + dx, z + dz)) {
                    nearest = Math.min(nearest, Math.max(Math.abs(dx), Math.abs(dz)) + Math.min(Math.abs(dx), Math.abs(dz)) / 2);
                }
            }
        }
        if (nearest == 99) {
            return;
        }
        int top = SEA_LEVEL - 2 - (int) (nearest * nearest * 0.45);
        for (int y = floorY; y <= top; y++) {
            canvas.set(x, y, z, y >= top - 1 ? "sand" : "stone");
        }
    }

    /** Fills everything that is not land with sea, down to a rolling sea floor. */
    public void flood(BlockVolume volume, java.util.function.BiPredicate<Integer, Integer> isLand) {
        int water = volume.palette().id("water");
        int sand = volume.palette().id("sand");
        int gravel = volume.palette().id("gravel");
        int bedrock = volume.palette().id("bedrock");
        for (int x = volume.minX(); x <= volume.maxX(); x++) {
            for (int z = volume.minZ(); z <= volume.maxZ(); z++) {
                volume.set(x, floorY - 1, z, bedrock);
                if (isLand.test(x, z)) {
                    continue;
                }
                int bed = floorY + (int) Math.round(2 + 2 * noise.fractal(x * 0.05, z * 0.05, 2));
                for (int y = floorY; y <= SEA_LEVEL; y++) {
                    if (volume.get(x, y, z) == 0) {
                        volume.set(x, y, z, y <= bed ? (noise.at(x * 0.1, 3, z * 0.1) > 0.2 ? gravel : sand) : water);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- caves

    private final class Digger {
        private final Canvas canvas;
        private final HeightField field;
        private final int radius;
        private final SplittableRandom random;
        private final List<List<int[]>> routes = new ArrayList<>();
        private int mainRoutes;

        Digger(Canvas canvas, HeightField field, int radius, SplittableRandom random) {
            this.canvas = canvas;
            this.field = field;
            this.radius = radius;
            this.random = random;
        }

        boolean allowed(int x, int y, int z, boolean entrance) {
            return Math.hypot(x, z) < radius * 0.84 && y - bottom(x, z, radius) >= 3 && field.isLand(x, z)
                    && (entrance || field.height(x, z) - y >= 7);
        }

        void brush(int x, int y, int z, int height) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int h = 1; h <= height; h++) {
                        canvas.set(x + dx, y + h, z + dz, "air");
                    }
                    if (canvas.isAir(x + dx, y, z + dz) && canvas.isAir(x + dx, y - 1, z + dz) && canvas.isAir(x + dx, y - 2, z + dz)) {
                        canvas.set(x + dx, y, z + dz, "cobblestone");
                    }
                }
            }
        }

        /** Walks from a to b one block at a time; the floor never changes by more than one block per step. */
        int[] tunnel(int[] a, int[] b, boolean entrance, boolean supports) {
            int x = a[0];
            int y = a[1];
            int z = a[2];
            int guard = 0;
            int step = 0;
            List<int[]> route = new ArrayList<>();
            routes.add(entrance ? mainRoutes++ : routes.size(), route);
            route.add(a);
            while ((x != b[0] || z != b[2]) && guard++ < 400) {
                int dx = b[0] - x;
                int dz = b[2] - z;
                boolean alongX = Math.abs(dx) > Math.abs(dz) ^ random.nextInt(5) == 0;
                if (alongX && dx == 0) {
                    alongX = false;
                } else if (!alongX && dz == 0) {
                    alongX = true;
                }
                int nx = x + (alongX ? Integer.signum(dx) : 0);
                int nz = z + (alongX ? 0 : Integer.signum(dz));
                int ny = y;
                int remaining = Math.abs(dx) + Math.abs(dz);
                if (y != b[1] && (step % 5 != 4 || remaining <= Math.abs(b[1] - y) + 1)) {
                    ny += Integer.signum(b[1] - y);
                }
                if (!allowed(nx, ny, nz, entrance)) {
                    if (ny != y && allowed(nx, y, nz, entrance)) {
                        ny = y;
                    } else if (!entrance) {
                        break;
                    }
                }
                x = nx;
                y = ny;
                z = nz;
                step++;
                route.add(new int[] {x, y, z});
                brush(x, y, z, 3 + (step % 4 == 0 ? 1 : 0));
                if (supports && step % 8 == 4 && field.height(x, z) - y > 6) {
                    int sx = alongX ? 0 : 1;
                    int sz = alongX ? 1 : 0;
                    for (int side = -2; side <= 2; side++) {
                        canvas.set(x + sx * side, y + 5, z + sz * side, spec.style.log() + (spec.style.log().endsWith("_log") || spec.style.log().endsWith("_stem") ? "[axis=" + (alongX ? "z" : "x") + "]" : ""));
                    }
                    canvas.set(x, y + 4, z, StructureGenerator.hanging(spec.style.lamp()));
                }
            }
            if (entrance) {
                // Arrived above or below the target: finish on a square spiral so the last part stays walkable.
                for (int i = 0; y != b[1] && i < 80; i++) {
                    int leg = i / 4 % 4;
                    x += leg == 0 ? 1 : leg == 2 ? -1 : 0;
                    z += leg == 1 ? 1 : leg == 3 ? -1 : 0;
                    y += Integer.signum(b[1] - y);
                    route.add(new int[] {x, y, z});
                    brush(x, y, z, 3);
                }
            }
            return new int[] {x, y, z};
        }

        /** Rebuilds steps that a neighbouring tunnel dug away, most important routes last so they win. */
        void repair() {
            for (int i = routes.size() - 1; i >= 0; i--) {
                for (int[] p : routes.get(i)) {
                    if (canvas.isAir(p[0], p[1], p[2])) {
                        canvas.set(p[0], p[1], p[2], "cobblestone");
                    }
                    for (int h = 1; h <= 3; h++) {
                        canvas.set(p[0], p[1] + h, p[2], "air");
                    }
                }
            }
        }

        void room(int[] at, double r, double height) {
            for (int x = (int) -r - 1; x <= r + 1; x++) {
                for (int z = (int) -r - 1; z <= r + 1; z++) {
                    double wobble = 1 + 0.25 * noise.at((at[0] + x) * 0.3, at[1], (at[2] + z) * 0.3);
                    double d = Math.hypot(x, z) / (r * wobble);
                    if (d >= 1) {
                        continue;
                    }
                    int top = (int) Math.round(height * Math.sqrt(1 - d * d));
                    for (int h = 1; h <= Math.max(2, top); h++) {
                        if (allowed(at[0] + x, at[1] + h, at[2] + z, false) || Math.hypot(x, z) < 1.5) {
                            canvas.set(at[0] + x, at[1] + h, at[2] + z, "air");
                        }
                    }
                }
            }
        }
    }

    /** Digs a connected cave system reached from every mine slot and returns its hubs and, marked with a fourth value, its side branches. */
    public List<int[]> caves(Canvas canvas, HeightField field, int radius, SplittableRandom random) {
        Digger digger = new Digger(canvas, field, radius, random);
        int surface = field.pad("SPAWN").y();
        int depth = surface - floorY;
        int hubs = size == ArenaSize.DUEL ? 2 : 3;
        List<int[]> hubPoints = new ArrayList<>();
        double turn = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < hubs; i++) {
            double level = hubs == 2 ? 0.45 + 0.32 * i : 0.36 + 0.24 * i;
            double r = radius * 0.2;
            hubPoints.add(new int[] {(int) Math.round(Math.cos(turn + i * 2.4) * r), surface - (int) Math.round(depth * level),
                (int) Math.round(Math.sin(turn + i * 2.4) * r)});
        }
        List<int[]> reachable = new ArrayList<>();
        int entrance = 0;
        for (HeightField.Pad pad : field.pads()) {
            if (pad.name().startsWith("MINE")) {
                int[] target = hubPoints.get(Math.min(entrance++, hubs - 1));
                int run = Math.abs(pad.x() - target[0]) + Math.abs(pad.z() - target[2]);
                int[] start = {pad.x(), pad.y(), pad.z()};
                if (run < (pad.y() - target[1]) * 1.3) {
                    // Too close for a walkable ramp: swing out sideways first.
                    int[] bend = {(int) Math.round(-pad.z() * 0.7), (pad.y() + target[1]) / 2, (int) Math.round(pad.x() * 0.7)};
                    start = digger.tunnel(start, bend, true, true);
                }
                int[] end = digger.tunnel(start, target, true, true);
                digger.tunnel(end, target, true, false);
            }
        }
        for (int i = 0; i < hubs; i++) {
            int[] hub = hubPoints.get(i);
            digger.room(hub, 4 + size.ordinal() * 0.7, 5);
            reachable.add(hub);
            if (i > 0) {
                int[] above = hubPoints.get(i - 1);
                int[] bend = {(int) Math.round(-(above[0] + hub[0]) * 0.9 + 3), (above[1] + hub[1]) / 2, (int) Math.round(-(above[2] + hub[2]) * 0.9 - 3)};
                digger.tunnel(digger.tunnel(above, bend, true, false), hub, true, false);
            }
            int branches = 2 + size.ordinal();
            for (int b = 0; b < branches; b++) {
                double angle = turn + i + b * Math.PI * 2 / branches + random.nextDouble() * 0.5;
                double length = radius * (0.5 + random.nextDouble() * 0.28);
                int[] end = {(int) Math.round(Math.cos(angle) * length), hub[1] + random.nextInt(7) - 3, (int) Math.round(Math.sin(angle) * length)};
                int[] reached = digger.tunnel(hub, end, false, false);
                if (b % 2 == 0) {
                    digger.room(reached, 3 + random.nextInt(3), 4);
                }
                reachable.add(new int[] {reached[0], reached[1], reached[2], 1});
            }
        }
        digger.repair();
        return reachable;
    }

    // ---------------------------------------------------------------- ore

    public Map<ResourceBudget.Ore, Integer> ores(Canvas canvas, HeightField field, int radius, ResourceBudget budget, SplittableRandom random) {
        List<List<int[]>> exposed = new ArrayList<>();
        List<List<int[]>> buried = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            exposed.add(new ArrayList<>());
            buried.add(new ArrayList<>());
        }
        int limit = (int) (radius * 0.92);
        for (int x = -limit; x <= limit; x++) {
            for (int z = -limit; z <= limit; z++) {
                if (x * x + z * z > limit * limit || !field.isLand(x, z)) {
                    continue;
                }
                int sector = (int) ((Math.atan2(z, x) + Math.PI) / (Math.PI / 4)) % 8;
                for (int y = bottom(x, z, radius) + 2; y < field.height(x, z) - 4 && y < BASE_Y; y++) {
                    if (!rock(canvas, x, y, z)) {
                        continue;
                    }
                    boolean open = canvas.isAir(x + 1, y, z) || canvas.isAir(x - 1, y, z) || canvas.isAir(x, y, z + 1) || canvas.isAir(x, y, z - 1)
                            || canvas.isAir(x, y + 1, z);
                    (open ? exposed : buried).get(sector).add(new int[] {x, y, z});
                }
            }
        }
        Map<ResourceBudget.Ore, Integer> placed = new EnumMap<>(ResourceBudget.Ore.class);
        int lowest = spec.hazard == MapSpec.Hazard.WATER ? floorY : BASE_Y - size.depth() - 5;
        for (ResourceBudget.Ore ore : ResourceBudget.Ore.values()) {
            int target = budget.ores().getOrDefault(ore, 0);
            int count = 0;
            int low = lowest + (int) ((BASE_Y - lowest) * ore.low());
            int high = lowest + (int) ((BASE_Y - lowest) * ore.high());
            for (int attempt = 0; attempt < 6000 && count < target; attempt++) {
                boolean visible = count < target * budget.visibleShare();
                List<int[]> pool = (visible ? exposed : buried).get(attempt % 8);
                if (pool.isEmpty()) {
                    continue;
                }
                int[] seed = pool.get(random.nextInt(pool.size()));
                boolean strict = attempt < 4000;
                if (strict && (seed[1] < low || seed[1] > high) || !rock(canvas, seed[0], seed[1], seed[2])) {
                    continue;
                }
                int vein = Math.min(target - count, Math.max(1, ore.veinSize() - random.nextInt(ore.veinSize() / 2 + 1)));
                count += vein(canvas, seed, vein, ore.block(), random);
            }
            placed.put(ore, count);
        }
        return placed;
    }

    private static boolean rock(Canvas canvas, int x, int y, int z) {
        return NATURAL_ROCK.contains(canvas.get(x, y, z).name());
    }

    private static int vein(Canvas canvas, int[] seed, int amount, String ore, SplittableRandom random) {
        int count = 0;
        int x = seed[0];
        int y = seed[1];
        int z = seed[2];
        for (int guard = 0; guard < amount * 12 && count < amount; guard++) {
            BlockState state = canvas.get(x, y, z);
            if (NATURAL_ROCK.contains(state.name())) {
                canvas.set(x, y, z, state.name().equals("deepslate") ? "deepslate_" + ore : ore);
                count++;
            }
            int nx = x + random.nextInt(3) - 1;
            int ny = y + random.nextInt(3) - 1;
            int nz = z + random.nextInt(3) - 1;
            String next = canvas.get(nx, ny, nz).name();
            if (NATURAL_ROCK.contains(next) || next.endsWith(ore)) {
                x = nx;
                y = ny;
                z = nz;
            }
        }
        return count;
    }

    /** Themed accents on cave walls, grouped by noise so they form patches instead of speckle. */
    public void decorateCaves(Canvas canvas, HeightField field, int radius) {
        if (spec.caveDecor.isEmpty()) {
            return;
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (!field.isLand(x, z)) {
                    continue;
                }
                for (int y = bottom(x, z, radius) + 2; y < field.height(x, z) - 5; y++) {
                    double n = noise.at(x * 0.16 + 33, y * 0.16, z * 0.16);
                    if (n < 0.3 || !rock(canvas, x, y, z)) {
                        continue;
                    }
                    if (canvas.isAir(x + 1, y, z) || canvas.isAir(x - 1, y, z) || canvas.isAir(x, y, z + 1) || canvas.isAir(x, y, z - 1)
                            || canvas.isAir(x, y + 1, z) || canvas.isAir(x, y - 1, z)) {
                        canvas.set(x, y, z, spec.caveDecor.get(n > 0.5 && spec.caveDecor.size() > 1 ? 1 : 0));
                    }
                }
            }
        }
    }
}
