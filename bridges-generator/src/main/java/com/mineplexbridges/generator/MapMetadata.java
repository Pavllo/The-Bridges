package com.mineplexbridges.generator;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Gameplay data of a generated map. Converts to and from the YAML files in the maps folder. */
public final class MapMetadata {

    public static final int GENERATOR_VERSION = 1;

    public record Point(double x, double y, double z, float yaw) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", x);
            map.put("y", y);
            map.put("z", z);
            map.put("yaw", (double) yaw);
            return map;
        }

        static Point of(Map<?, ?> map) {
            return new Point(number(map, "x"), number(map, "y"), number(map, "z"), (float) number(map, "yaw"));
        }
    }

    /** A cylinder (radius above zero) or a cuboid. */
    public record Region(String id, int team, double centerX, double centerZ, double radius,
                         int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        public static Region cylinder(String id, int team, double x, double z, double radius, int minY, int maxY) {
            return new Region(id, team, x, z, radius, (int) Math.floor(x - radius), minY, (int) Math.floor(z - radius),
                    (int) Math.ceil(x + radius), maxY, (int) Math.ceil(z + radius));
        }

        public static Region cuboid(String id, int team, int x1, int y1, int z1, int x2, int y2, int z2) {
            return new Region(id, team, 0, 0, 0, Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                    Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
        }

        public boolean contains(double x, double y, double z) {
            if (x < minX || x >= maxX + 1 || y < minY || y >= maxY + 1 || z < minZ || z >= maxZ + 1) {
                return false;
            }
            return radius <= 0 || (x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ) <= radius * radius;
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id);
            map.put("team", team);
            map.put("type", radius > 0 ? "CYLINDER" : "CUBOID");
            if (radius > 0) {
                map.put("center", List.of(centerX, centerZ));
                map.put("radius", radius);
            }
            map.put("min", List.of(minX, minY, minZ));
            map.put("max", List.of(maxX, maxY, maxZ));
            return map;
        }

        static Region of(Map<?, ?> map) {
            List<?> center = map.get("center") instanceof List<?> list ? list : List.of(0, 0);
            List<?> min = (List<?>) map.get("min");
            List<?> max = (List<?>) map.get("max");
            double radius = map.get("radius") instanceof Number n ? n.doubleValue() : 0;
            return new Region(String.valueOf(map.get("id")), (int) number(map, "team"), ((Number) center.get(0)).doubleValue(),
                    ((Number) center.get(1)).doubleValue(), radius, ((Number) min.get(0)).intValue(), ((Number) min.get(1)).intValue(),
                    ((Number) min.get(2)).intValue(), ((Number) max.get(0)).intValue(), ((Number) max.get(1)).intValue(), ((Number) max.get(2)).intValue());
        }
    }

    public record Bridge(String id, int team, int width, int[] start, int[] end, List<int[]> path, List<String> materials, int blocks, double length) { }

    public record Loot(int x, int y, int z, String tier) { }

    public record Animal(String type, double x, double y, double z) { }

    public String id;
    public String displayName;
    public String theme;
    public String category;
    public long seed;
    public String layout;
    public String size;
    public String hazard;
    public int teamCount;
    public int maxPlayers;
    public int minY;
    public int voidY;
    public int waterY;
    public Point spectator;
    public Point waiting;
    public final Map<Integer, List<Point>> teamSpawns = new LinkedHashMap<>();
    public final List<Region> teamIslands = new ArrayList<>();
    public Region centralIsland;
    public final List<Region> protectedRegions = new ArrayList<>();
    public final List<Region> safeWater = new ArrayList<>();
    public Region bounds;
    public final List<Bridge> bridges = new ArrayList<>();
    /** Named interaction points; used by lobbies for NPCs, portals and leaderboards. */
    public final Map<String, Point> points = new LinkedHashMap<>();
    public final List<Loot> loot = new ArrayList<>();
    public final List<Animal> animals = new ArrayList<>();
    public final Map<Integer, Map<String, Integer>> resources = new LinkedHashMap<>();
    public final Map<Integer, Integer> islandArea = new LinkedHashMap<>();
    public int generatorVersion = GENERATOR_VERSION;
    public boolean validated;
    public final List<String> warnings = new ArrayList<>();
    public final List<String> errors = new ArrayList<>();

    private static double number(Map<?, ?> map, String key) {
        return map.get(key) instanceof Number n ? n.doubleValue() : 0;
    }

    private static List<Integer> list(int[] values) {
        List<Integer> list = new ArrayList<>();
        for (int value : values) {
            list.add(value);
        }
        return list;
    }

    private static int[] ints(Object value) {
        return ((List<?>) value).stream().mapToInt(v -> ((Number) v).intValue()).toArray();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", id);
        root.put("display-name", displayName);
        root.put("theme", theme);
        root.put("category", category);
        root.put("seed", seed);
        root.put("layout", layout);
        root.put("size", size);
        root.put("hazard", hazard);
        root.put("teams", ordered("count", teamCount, "max-players", maxPlayers));
        root.put("world", ordered("min-y", minY, "void-y", voidY, "water-y", waterY, "bounds", bounds == null ? null : bounds.toMap()));
        Map<String, Object> spawns = ordered("spectator", spectator.toMap(), "waiting", waiting.toMap());
        Map<String, Object> teams = new LinkedHashMap<>();
        teamSpawns.forEach((team, points) -> teams.put(Integer.toString(team), points.stream().map(Point::toMap).toList()));
        spawns.put("teams", teams);
        if (!points.isEmpty()) {
            Map<String, Object> named = new LinkedHashMap<>();
            points.forEach((name, point) -> named.put(name, point.toMap()));
            spawns.put("points", named);
        }
        root.put("spawns", spawns);
        root.put("regions", ordered("team-islands", teamIslands.stream().map(Region::toMap).toList(),
                "central-island", centralIsland == null ? null : centralIsland.toMap(),
                "protected-regions", protectedRegions.stream().map(Region::toMap).toList(),
                "safe-water", safeWater.stream().map(Region::toMap).toList()));
        List<Object> definitions = new ArrayList<>();
        for (Bridge b : bridges) {
            definitions.add(ordered("id", b.id(), "team", b.team(), "width", b.width(), "start", list(b.start()), "end", list(b.end()),
                    "path", b.path().stream().map(MapMetadata::list).toList(), "materials", b.materials(), "blocks", b.blocks(),
                    "length", Math.round(b.length() * 10) / 10.0));
        }
        root.put("bridges", ordered("definitions", definitions));
        root.put("loot", ordered("positions", loot.stream().map(l -> ordered("x", l.x(), "y", l.y(), "z", l.z(), "tier", l.tier())).toList()));
        root.put("animals", animals.stream().map(a -> ordered("type", a.type(), "x", a.x(), "y", a.y(), "z", a.z())).toList());
        Map<String, Object> ores = new LinkedHashMap<>();
        resources.forEach((team, counts) -> ores.put(Integer.toString(team), new LinkedHashMap<>(counts)));
        Map<String, Object> areas = new LinkedHashMap<>();
        islandArea.forEach((team, area) -> areas.put(Integer.toString(team), area));
        root.put("resources", ordered("per-team", ores, "island-area", areas));
        root.put("generation", ordered("version", generatorVersion, "validated", validated, "warnings", new ArrayList<>(warnings), "errors", new ArrayList<>(errors)));
        return root;
    }

    private static Map<String, Object> ordered(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    public String toYaml() {
        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.AUTO);
        options.setWidth(160);
        return new Yaml(options).dump(toMap());
    }

    public static MapMetadata fromYaml(String yaml) {
        Map<String, Object> root = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
        return fromMap(root);
    }

    private static Map<?, ?> section(Map<?, ?> map, String key) {
        return map.get(key) instanceof Map<?, ?> m ? m : Map.of();
    }

    private static List<?> items(Map<?, ?> map, String key) {
        return map.get(key) instanceof List<?> l ? l : List.of();
    }

    public static MapMetadata fromMap(Map<?, ?> root) {
        MapMetadata m = new MapMetadata();
        m.id = String.valueOf(root.get("id"));
        m.displayName = String.valueOf(root.get("display-name"));
        m.theme = String.valueOf(root.get("theme"));
        m.category = String.valueOf(root.get("category"));
        m.seed = root.get("seed") instanceof Number n ? n.longValue() : 0;
        m.layout = String.valueOf(root.get("layout"));
        m.size = String.valueOf(root.get("size"));
        m.hazard = String.valueOf(root.get("hazard"));
        m.teamCount = (int) number(section(root, "teams"), "count");
        m.maxPlayers = (int) number(section(root, "teams"), "max-players");
        Map<?, ?> world = section(root, "world");
        m.minY = (int) number(world, "min-y");
        m.voidY = (int) number(world, "void-y");
        m.waterY = (int) number(world, "water-y");
        m.bounds = Region.of(section(world, "bounds"));
        Map<?, ?> spawns = section(root, "spawns");
        m.spectator = Point.of(section(spawns, "spectator"));
        m.waiting = Point.of(section(spawns, "waiting"));
        section(spawns, "teams").forEach((team, points) -> m.teamSpawns.put(Integer.parseInt(String.valueOf(team)),
                ((List<?>) points).stream().map(p -> Point.of((Map<?, ?>) p)).toList()));
        section(spawns, "points").forEach((name, point) -> m.points.put(String.valueOf(name), Point.of((Map<?, ?>) point)));
        Map<?, ?> regions = section(root, "regions");
        items(regions, "team-islands").forEach(r -> m.teamIslands.add(Region.of((Map<?, ?>) r)));
        m.centralIsland = regions.get("central-island") instanceof Map<?, ?> c ? Region.of(c) : null;
        items(regions, "protected-regions").forEach(r -> m.protectedRegions.add(Region.of((Map<?, ?>) r)));
        items(regions, "safe-water").forEach(r -> m.safeWater.add(Region.of((Map<?, ?>) r)));
        for (Object item : items(section(root, "bridges"), "definitions")) {
            Map<?, ?> b = (Map<?, ?>) item;
            m.bridges.add(new Bridge(String.valueOf(b.get("id")), (int) number(b, "team"), (int) number(b, "width"), ints(b.get("start")), ints(b.get("end")),
                    items(b, "path").stream().map(MapMetadata::ints).toList(), items(b, "materials").stream().map(String::valueOf).toList(),
                    (int) number(b, "blocks"), number(b, "length")));
        }
        for (Object item : items(section(root, "loot"), "positions")) {
            Map<?, ?> l = (Map<?, ?>) item;
            m.loot.add(new Loot((int) number(l, "x"), (int) number(l, "y"), (int) number(l, "z"), String.valueOf(l.get("tier"))));
        }
        for (Object item : items(root, "animals")) {
            Map<?, ?> a = (Map<?, ?>) item;
            m.animals.add(new Animal(String.valueOf(a.get("type")), number(a, "x"), number(a, "y"), number(a, "z")));
        }
        section(section(root, "resources"), "per-team").forEach((team, counts) -> {
            Map<String, Integer> values = new LinkedHashMap<>();
            ((Map<?, ?>) counts).forEach((k, v) -> values.put(String.valueOf(k), ((Number) v).intValue()));
            m.resources.put(Integer.parseInt(String.valueOf(team)), values);
        });
        section(section(root, "resources"), "island-area").forEach((team, area) ->
                m.islandArea.put(Integer.parseInt(String.valueOf(team)), ((Number) area).intValue()));
        Map<?, ?> generation = section(root, "generation");
        m.generatorVersion = (int) number(generation, "version");
        m.validated = Boolean.TRUE.equals(generation.get("validated"));
        items(generation, "warnings").forEach(w -> m.warnings.add(String.valueOf(w)));
        items(generation, "errors").forEach(e -> m.errors.add(String.valueOf(e)));
        return m;
    }
}
