package com.mineplexbridges.generator.cli;

import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.ArenaSize;
import com.mineplexbridges.generator.MapGenerator;
import com.mineplexbridges.generator.MapSpec;
import com.mineplexbridges.generator.MapValidator;
import com.mineplexbridges.generator.ValidationReport;
import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.lobby.LobbyGenerator;
import com.mineplexbridges.generator.maps.MapLibrary;
import com.mineplexbridges.schematic.BridgeMapFile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Standalone generator. Needs no Minecraft server. */
public final class GeneratorCli {

    private static final Set<String> OPTIONS = Set.of("map", "seed", "variant", "output", "size", "teams", "formats", "file");

    private GeneratorCli() {
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        System.exit(run(args));
    }

    static int run(String[] args) {
        try {
            if (args.length == 0 || args[0].equals("help")) {
                usage();
                return 0;
            }
            Map<String, String> options = options(args);
            BlockRegistry registry = new BlockRegistry();
            MapLibrary library = new MapLibrary();
            Path output = Path.of(options.getOrDefault("output", "generated-maps"));
            return switch (args[0]) {
                case "list" -> {
                    library.all().forEach(m -> System.out.printf("%-22s %-22s %-8s %-9s %s%n", m.id(), m.name(), m.classic() ? "classic" : "modern", m.layout(), m.hazard()));
                    LobbyGenerator.ids().forEach(id -> System.out.printf("%-22s lobby%n", id));
                    yield 0;
                }
                case "generate" -> {
                    String id = options.get("map");
                    if (id == null) {
                        System.err.println("--map is required");
                        yield 2;
                    }
                    yield generate(registry, library, id, options, output) ? 0 : 1;
                }
                case "generateall" -> {
                    boolean ok = true;
                    for (String id : library.ids()) {
                        ok &= generate(registry, library, id, options, output);
                    }
                    for (String id : LobbyGenerator.ids()) {
                        ok &= generate(registry, library, id, options, output);
                    }
                    yield ok ? 0 : 1;
                }
                case "validate" -> {
                    ArenaMap map = BridgeMapFile.read(Path.of(options.getOrDefault("file", "")), registry);
                    if (map.metadata().category.equals("LOBBY")) {
                        new MapValidator().validateLobby(map);
                    } else {
                        new MapValidator().validate(map);
                    }
                    System.out.println(ValidationReport.of(map).toMarkdown());
                    yield map.metadata().validated ? 0 : 1;
                }
                default -> {
                    System.err.println("Unknown command " + args[0]);
                    usage();
                    yield 2;
                }
            };
        } catch (IllegalArgumentException | IOException e) {
            System.err.println("Error: " + e.getMessage());
            return 2;
        }
    }

    private static boolean generate(BlockRegistry registry, MapLibrary library, String id, Map<String, String> options, Path output) throws IOException {
        long seed = options.containsKey("seed") ? Long.parseLong(options.get("seed")) : MapLibrary.defaultSeed(id);
        List<String> formats = List.of(options.getOrDefault("formats", "bmap,schem,yml,preview,report").split(","));
        String variant = options.getOrDefault("variant", "both").toUpperCase(Locale.ROOT);
        ArenaMap map;
        if (LobbyGenerator.ids().contains(id)) {
            map = new LobbyGenerator(registry).generate(id, seed);
        } else {
            MapSpec spec = library.find(id).orElseThrow(() -> new IllegalArgumentException("Unknown map " + id + ". Use 'list' to see every map."));
            ArenaSize size = ArenaSize.valueOf(options.getOrDefault("size", "CLASSIC").toUpperCase(Locale.ROOT));
            map = new MapGenerator(registry).generate(spec, size, Integer.parseInt(options.getOrDefault("teams", "4")), seed);
        }
        MapExporter.export(map, output, formats, variant);
        System.out.printf("%-22s %s  %d blocks  %d ms%n", id, map.metadata().validated ? "valid  " : "INVALID", map.blocks().countBlocks(), map.generationMillis());
        map.metadata().errors.forEach(e -> System.out.println("    " + e));
        return map.metadata().validated;
    }

    private static Map<String, String> options(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            String name = args[i].startsWith("--") ? args[i].substring(2) : "";
            if (!OPTIONS.contains(name) || i + 1 >= args.length) {
                throw new IllegalArgumentException("Unknown or incomplete option " + args[i]);
            }
            options.put(name, args[i + 1]);
        }
        return options;
    }

    private static void usage() {
        System.out.println("""
                Bridges map generator

                  list                               every arena and lobby
                  generate --map <id> [options]      one map
                  generateall [options]              every arena and lobby
                  validate --file <map.bmap>         re-check an exported map

                Options
                  --seed <number>                    default: fixed per map
                  --variant no_bridges|with_bridges|both
                  --size DUEL|SMALL|MEDIUM|CLASSIC|MEGA
                  --teams 2|4
                  --formats bmap,schem,yml,preview,report
                  --output <folder>                  default: generated-maps""");
    }
}
