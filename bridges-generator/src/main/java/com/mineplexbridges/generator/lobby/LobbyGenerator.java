package com.mineplexbridges.generator.lobby;

import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.BlockConnector;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.MapValidator;
import com.mineplexbridges.generator.Noise;
import com.mineplexbridges.generator.arch.Flora;
import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.arch.StructureGenerator.Roof;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.Canvas;
import com.mineplexbridges.generator.block.StatePalette;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/** Builds the five main lobbies. Every interaction point is recorded with the direction its NPC looks. */
public final class LobbyGenerator {

    public static final List<String> POINTS = List.of("quick_play", "classic", "duels", "doubles", "squads", "mega", "modern",
            "kit_shop", "cosmetics", "leaderboards", "quests", "tutorial", "board_wins", "board_kills", "board_level");

    private static final int FLOOR = 64;
    private static final Map<String, String> NAMES = names();

    private final BlockRegistry registry;
    private Canvas world;
    private StructureGenerator arch;
    private Noise noise;
    private SplittableRandom random;
    private MapMetadata meta;

    public LobbyGenerator(BlockRegistry registry) {
        this.registry = registry;
    }

    private static Map<String, String> names() {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("void_citadel_hub", "Void Citadel Hub");
        names.put("seasons_sanctuary", "Seasons Sanctuary");
        names.put("clockwork_atrium", "Clockwork Atrium");
        names.put("trial_bastion_lobby", "Trial Bastion Lobby");
        names.put("aether_observatory", "Aether Observatory");
        return names;
    }

    public static List<String> ids() {
        return List.copyOf(NAMES.keySet());
    }

    public synchronized ArenaMap generate(String id, long seed) {
        if (!NAMES.containsKey(id)) {
            throw new IllegalArgumentException("Unknown lobby " + id);
        }
        long started = System.nanoTime();
        noise = new Noise(seed);
        random = new SplittableRandom(seed);
        meta = new MapMetadata();
        BlockVolume volume = new BlockVolume(new StatePalette(registry), -75, 10, -75, 75, 150, 75);
        world = new Canvas(volume).at(0, FLOOR, 0);
        switch (id) {
            case "void_citadel_hub" -> voidCitadel();
            case "seasons_sanctuary" -> seasons();
            case "clockwork_atrium" -> clockwork();
            case "trial_bastion_lobby" -> trialBastion();
            default -> observatory();
        }
        BlockConnector.connect(volume);
        meta.id = id;
        meta.displayName = NAMES.get(id);
        meta.theme = id.toUpperCase(java.util.Locale.ROOT);
        meta.category = "LOBBY";
        meta.seed = seed;
        meta.layout = "LOBBY";
        meta.size = "LOBBY";
        meta.hazard = "VOID";
        meta.minY = volume.minY();
        meta.voidY = volume.minY() + 10;
        meta.waterY = volume.minY();
        meta.bounds = MapMetadata.Region.cuboid("bounds", -1, -75, 0, -75, 75, 160, 75);
        meta.spectator = meta.waiting;
        ArenaMap map = new ArenaMap(meta, volume, List.of(), List.of(), (System.nanoTime() - started) / 1_000_000);
        new MapValidator().validateLobby(map);
        return map;
    }

    // ---------------------------------------------------------------- shared pieces

    private void spawn(int y) {
        meta.waiting = new MapMetadata.Point(0.5, FLOOR + y, 0.5, 180);
    }

    /** Records an interaction point; the NPC looks toward local north. */
    private void point(String name, Canvas c, int x, int y, int z) {
        float yaw = switch (c.turns()) {
            case 1 -> -90;
            case 2 -> 0;
            case 3 -> 90;
            default -> 180;
        };
        meta.points.put(name, new MapMetadata.Point(c.worldX(x, z) + 0.5, c.worldY(y), c.worldZ(x, z) + 0.5, yaw));
        c.clear(x, y, z, x, y + 1, z);
    }

    /** Rock hanging under a floor, tapering into the void. */
    private void underside(Canvas c, int radius, int depth, String rock, String alternate) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double d = Math.hypot(x, z) / radius;
                if (d > 1) {
                    continue;
                }
                double rough = noise.fractal(c.worldX(x, z) * 0.12, c.worldZ(x, z) * 0.12, 2);
                int bottom = (int) Math.round(depth * Math.pow(1 - d * d, 0.6) * (1 + rough * 0.5)) + 1;
                for (int y = 1; y <= bottom; y++) {
                    c.setIfAir(x, -y, z, noise.at(c.worldX(x, z) * 0.15, y * 0.15, c.worldZ(x, z) * 0.15) > 0.25 ? alternate : rock);
                }
            }
        }
    }

    private void railRing(Canvas c, double radius, String rail, int openHalfWidth) {
        int r = (int) Math.ceil(radius);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                double d = Math.hypot(x, z);
                if (d <= radius + 0.15 && d > radius - 0.85 && Math.abs(x) > openHalfWidth && Math.abs(z) > openHalfWidth) {
                    c.set(x, 1, z, rail);
                }
            }
        }
    }

    private void causeway(Canvas c, int half, int fromZ, int toZ) {
        for (int z = fromZ; z <= toZ; z++) {
            c.fill(-half, 0, -z, half, 0, -z, arch.style().floor());
            c.set(-half, 0, -z, arch.style().trim());
            c.set(half, 0, -z, arch.style().trim());
            c.set(-half, 1, -z, arch.style().rail());
            c.set(half, 1, -z, arch.style().rail());
            c.fill(-half + 1, -1, -z, half - 1, -1, -z, arch.style().wall());
            if (z % 6 == 0) {
                c.set(-half, 2, -z, arch.style().lamp());
                c.set(half, 2, -z, arch.style().lamp());
            }
        }
    }

    /** Portal frame with a glowing glass sheet; players use the NPC in front of it. */
    private void portal(Canvas c, int half, int height, String frame, String sheet) {
        for (int x = -half; x <= half; x++) {
            for (int y = 0; y <= height; y++) {
                boolean edge = Math.abs(x) == half || y == height;
                c.set(x, y, 0, edge ? frame : y == 0 ? arch.style().trim() : sheet);
            }
        }
        c.set(0, height + 1, 0, arch.style().glow());
    }

    private void boards(Canvas c, int y, int z, String frame, String panel) {
        String[] names = {"board_wins", "board_kills", "board_level"};
        for (int i = 0; i < 3; i++) {
            int x = (i - 1) * 6;
            c.fill(x - 2, y, z + 1, x + 2, y + 5, z + 1, frame);
            c.fill(x - 1, y + 1, z + 1, x + 1, y + 4, z + 1, panel);
            point(names[i], c, x, y, z);
        }
    }

    private void shopStall(Canvas c, String canopy) {
        c.fill(-2, 0, 0, 2, 0, 2, arch.style().floor());
        for (int side = -1; side <= 1; side += 2) {
            c.fill(side * 3, 1, -1, side * 3, 3, -1, arch.style().fence());
            c.fill(side * 3, 1, 2, side * 3, 3, 2, arch.style().fence());
        }
        for (int x = -3; x <= 3; x++) {
            c.fill(x, 4, -2, x, 4, 2, Math.floorMod(x, 2) == 0 ? canopy : "white_wool");
        }
        c.set(-2, 1, 2, "barrel[facing=up]");
        c.set(2, 1, 2, "chest[facing=north]");
        c.set(0, 3, 0, StructureGenerator.hanging(arch.style().lamp()));
    }

    private void use(Style style) {
        arch = new StructureGenerator(style, noise);
    }

    // ---------------------------------------------------------------- 1. Void Citadel Hub

    private void voidCitadel() {
        use(Style.of("wall=stone_bricks", "aged=mossy_stone_bricks", "trim=polished_deepslate", "pillar=dark_oak_log", "plank=dark_oak_planks", "floor=stone_bricks",
                "roof=dark_oak", "fence=dark_oak_fence", "glass=green_stained_glass_pane", "accent=emerald_block", "rail=stone_brick_wall", "glow=verdant_froglight", "log=dark_oak_log"));
        underside(world, 21, 26, "deepslate", "mossy_cobblestone");
        world.disc(0, 0, 0, 20, "stone_bricks");
        world.ring(0, 0, 0, 20, 1, "polished_deepslate");
        world.ring(0, 0, 0, 14, 1, "waxed_oxidized_cut_copper");
        world.ring(0, 0, 0, 7, 1, "emerald_block");
        world.disc(0, 0, 0, 3, "chiseled_stone_bricks");
        railRing(world, 20, "stone_brick_wall", 4);
        spawn(1);
        for (int i = 0; i < 4; i++) {
            Canvas c = world.rotate(i);
            causeway(c, 4, 18, 36);
            Canvas wing = c.at(0, 0, -46);
            underside(wing, 12, 18, "deepslate", "stone");
            wing.disc(0, 0, 0, 12, "stone_bricks");
            wing.ring(0, 0, 0, 12, 1, "polished_deepslate");
            for (int x = -12; x <= 12; x++) {
                for (int z = -12; z <= 12; z++) {
                    double d = Math.hypot(x, z);
                    if (d <= 12.15 && d > 11.15 && !(Math.abs(x) <= 3 && z > 0)) {
                        wing.set(x, 1, z, "stone_brick_wall");
                    }
                }
            }
            arch.gatehouse(c.at(0, 0, -21).rotate(2), 3, 9, Roof.CONE);
            arch.roundTower(c.at(23, 0, -23), 6, 26, Roof.CONE);
            underside(c.at(23, 0, -23), 8, 16, "deepslate", "stone");
            c.line(14, 0, -14, 19, 0, -19, "stone_bricks");
            for (int b = -1; b <= 1; b++) {
                c.line(14 + b, 0, -14, 19 + b, 0, -19, "stone_bricks");
            }
            c.clear(14, 1, -14, 14, 1, -14);
            c.set(13, 1, -15, "stone_brick_wall");
            c.set(15, 1, -13, "stone_brick_wall");
            for (int banner = -1; banner <= 1; banner += 2) {
                c.set(banner * 6, 1, -17, "polished_deepslate");
                c.set(banner * 6, 2, -17, "green_banner[rotation=0]");
            }
            // Suspended rocks with falling water between the wings.
            Canvas rock = c.at(40, 6 + i * 3, -30);
            underside(rock, 7, 11, "stone", "mossy_cobblestone");
            rock.disc(0, 0, 0, 7, "grass_block");
            Flora.tree(rock.at(-2, 1, 2), Flora.Tree.DARK_OAK, random);
            rock.fill(5, 0, 0, 6, 0, 1, "water");
            arch.waterfall(rock.at(7, 0, 0), 1, 40);
        }
        Canvas north = world.at(0, 0, -46);
        portal(north.at(-6, 0, -6), 2, 6, "waxed_oxidized_copper", "green_stained_glass");
        portal(north.at(0, 0, -9), 2, 7, "waxed_oxidized_copper", "green_stained_glass");
        portal(north.at(6, 0, -6), 2, 6, "waxed_oxidized_copper", "green_stained_glass");
        Canvas northFacing = north.rotate(2);
        point("squads", northFacing, 6, 1, 4);
        point("classic", northFacing, 0, 1, 7);
        point("mega", northFacing, -6, 1, 4);
        Canvas west = world.rotate(3).at(0, 0, -46);
        portal(west.at(-6, 0, -6), 2, 6, "waxed_oxidized_copper", "lime_stained_glass");
        portal(west.at(0, 0, -9), 2, 7, "waxed_oxidized_copper", "lime_stained_glass");
        portal(west.at(6, 0, -6), 2, 6, "waxed_oxidized_copper", "lime_stained_glass");
        Canvas westFacing = west.rotate(2);
        point("duels", westFacing, 6, 1, 4);
        point("modern", westFacing, 0, 1, 7);
        point("doubles", westFacing, -6, 1, 4);
        Canvas east = world.rotate(1).at(0, 0, -46);
        shopStall(east.at(-6, 0, -3).rotate(2), "green_wool");
        shopStall(east.at(6, 0, -3).rotate(2), "green_wool");
        arch.temple(east.at(0, 0, 0), 2, 2, 5);
        Canvas eastFacing = east.rotate(2);
        point("kit_shop", eastFacing, 6, 1, 3);
        point("cosmetics", eastFacing, -6, 1, 3);
        point("tutorial", eastFacing, 0, 1, 7);
        Canvas south = world.rotate(2).at(0, 0, -46);
        for (int side = -1; side <= 1; side += 2) {
            for (int z = -6; z <= 6; z += 4) {
                arch.pillar(south, side * 9, z > 4 ? 4 : z, 8);
            }
        }
        south.fill(-9, 9, -8, 9, 9, 5, "dark_oak_planks");
        arch.hipRoof(south.at(0, 9, 0), -10, -9, 10, 6);
        Canvas southFacing = south.rotate(2);
        boards(southFacing, 1, 6, "polished_deepslate", "green_wool");
        point("leaderboards", southFacing, -8, 1, 2);
        point("quests", southFacing, 8, 1, 2);
        point("quick_play", world.rotate(2), 0, 1, 11);
        undercroft();
    }

    /** A furnished chamber below the citadel, reached by a wide straight stair in the plaza. */
    private void undercroft() {
        Canvas c = world.at(0, -8, 0);
        for (int y = 0; y <= 5; y++) {
            c.disc(0, y, 0, 11, y == 0 ? "polished_deepslate" : "air");
            if (y > 0) {
                c.ring(0, y, 0, 11.6, 1.2, y == 3 ? "waxed_oxidized_cut_copper" : "stone_bricks");
            }
        }
        for (int i = 0; i < 4; i++) {
            Canvas side = c.rotate(i);
            side.fill(6, 1, 6, 6, 5, 6, "polished_deepslate");
            side.set(5, 4, 5, "lantern[hanging=true]");
            side.set(5, 5, 5, "stone_bricks");
            side.set(9, 1, 2, "decorated_pot");
            side.set(9, 1, -2, "emerald_block");
        }
        // Stair: eight steps from the plaza down to the chamber floor.
        Canvas stair = world.at(10, 0, 4);
        for (int i = 0; i <= 7; i++) {
            for (int w = 0; w < 3; w++) {
                stair.clear(-i, -i, w, -i, 1, w);
                stair.set(-i, -i - 1, w, "stone_brick_stairs[facing=east]");
                if (i > 3) {
                    stair.set(-i, -i + 4, w, "stone_bricks");
                    stair.set(-i, 0, w, "stone_bricks");
                }
            }
        }
        for (int i = 0; i <= 3; i++) {
            stair.set(-i, 1, -1, "stone_brick_wall");
            stair.set(-i, 1, 3, "stone_brick_wall");
        }
        stair.fill(-4, 1, -1, -4, 1, 3, "stone_brick_wall");
    }

    // ---------------------------------------------------------------- 2. Seasons Sanctuary

    private void seasons() {
        use(Style.of("wall=polished_diorite", "aged=diorite", "trim=polished_andesite", "pillar=quartz_pillar", "plank=birch_planks", "floor=smooth_stone", "roof=spruce",
                "fence=birch_fence", "accent=gold_block", "rail=birch_fence", "glow=ochre_froglight"));
        underside(world, 48, 30, "stone", "andesite");
        String[] ground = {"grass_block", "moss_block", "podzol", "snow_block"};
        for (int x = -48; x <= 48; x++) {
            for (int z = -48; z <= 48; z++) {
                double d = Math.hypot(x, z);
                if (d > 48) {
                    continue;
                }
                int quadrant = x >= 0 ? (z < 0 ? 0 : 1) : (z >= 0 ? 2 : 3);
                boolean stream = d > 15 && (Math.abs(x) <= 2 || Math.abs(z) <= 2) && d < 47;
                world.set(x, 0, z, d <= 14 ? "smooth_stone" : stream ? "water" : ground[quadrant]);
                world.set(x, -1, z, stream ? "stone" : "dirt");
                world.set(x, -2, z, "stone");
                if (d > 47) {
                    world.set(x, 1, z, "birch_fence");
                }
            }
        }
        world.ring(0, 0, 0, 14, 1, "gold_block");
        spawnRing();
        Flora.Tree[] trees = {Flora.Tree.CHERRY, Flora.Tree.OAK, Flora.Tree.GOLDEN, Flora.Tree.SPRUCE};
        String[][] plants = {{"pink_petals[flower_amount=4]", "pink_tulip"}, {"poppy", "sunflower[half=lower]"}, {"leaf_litter", "brown_mushroom"}, {"snow", "fern"}};
        String[][] games = {{"classic", "squads"}, {"mega", "modern"}, {"duels", "doubles"}, {"kit_shop", "cosmetics"}};
        for (int q = 0; q < 4; q++) {
            Canvas c = world.rotate(q);
            // Quadrant q spans +x / -z in its own rotation.
            for (int half = -2; half <= 2; half++) {
                c.set(14, 0, -5 + half, "smooth_stone");
            }
            for (int step = 0; step < 24; step++) {
                int x = 9 + step;
                for (int w = -1; w <= 1; w++) {
                    c.set(x, 0, -x + w, "polished_andesite");
                    c.set(x + 1, 0, -x + w, "polished_andesite");
                }
            }
            Canvas clearing = c.at(27, 0, -27);
            clearing.disc(0, 0, 0, 7, "polished_andesite");
            clearing.ring(0, 0, 0, 7, 1, "gold_block");
            pergola(clearing, q);
            Canvas look = clearing.rotate(2);
            point(games[q][0], look, -3, 1, 2);
            point(games[q][1], look, 3, 1, 2);
            int[][] spots = {{38, -14}, {14, -38}, {39, -24}, {24, -39}, {21, -11}, {11, -21}, {32, -9}, {9, -32}, {44, -9}, {9, -44}};
            for (int[] spot : spots) {
                Flora.tree(c.at(spot[0], 1, spot[1]), trees[q], random);
            }
            for (int i = 0; i < 170; i++) {
                int x = 4 + random.nextInt(42);
                int z = -4 - random.nextInt(42);
                String base = c.get(x, 0, z).name();
                if (Math.hypot(x, z) < 46 && c.isAir(x, 1, z) && !base.equals("polished_andesite") && !base.equals("water") && !base.equals("smooth_stone")
                        && !base.equals("gold_block")) {
                    String plant = plants[q][random.nextInt(2)];
                    if (plant.startsWith("sunflower")) {
                        c.set(x, 2, z, "sunflower[half=upper]");
                    }
                    c.set(x, 1, z, plant);
                }
            }
            // Bridges over the streams, and falls over the rim.
            for (int distance : new int[] {20, 36}) {
                for (int s = -4; s <= 4; s++) {
                    int rise = Math.abs(s) <= 2 ? 1 : 0;
                    c.fill(s, rise, -distance - 1, s, rise, -distance + 1, rise == 1 ? "polished_andesite_slab" : "polished_andesite");
                }
            }
            c.fill(-2, 1, -47, 2, 1, -46, "air");
            c.fill(-2, 0, -48, 2, 0, -46, "water");
            arch.waterfall(c.at(-2, 0, -49), 5, 40);
            c.set(-3, 1, -46, "birch_fence");
            c.set(3, 1, -46, "birch_fence");
            c.fill(-2, 1, -45, 2, 1, -45, "birch_fence");
        }
        Canvas south = world.rotate(2);
        point("quick_play", south, 0, 1, 11);
        point("tutorial", world, 0, 1, 11);
        Canvas east = world.rotate(1);
        point("quests", east.rotate(2), 0, 1, 11);
        point("leaderboards", east, 0, 1, 11);
        meta.points.put("board_wins", new MapMetadata.Point(7.5, 65, -7.5, 45));
        meta.points.put("board_kills", new MapMetadata.Point(7.5, 65, 8.5, 135));
        meta.points.put("board_level", new MapMetadata.Point(-6.5, 65, 8.5, -135));
    }

    /** The world tree above a ring fountain, with the arrival platform in front of it. */
    private void spawnRing() {
        world.disc(0, 0, 0, 4, "smooth_stone");
        for (int i = 0; i < 4; i++) {
            Canvas c = world.rotate(i);
            c.fill(5, 0, 5, 6, 0, 6, "water");
            c.walls(4, 1, 4, 7, 1, 7, "polished_andesite_slab");
            c.clear(5, 1, 5, 6, 1, 6);
            c.fill(5, 1, 5, 5, 10, 5, "stripped_birch_log");
            c.line(5, 10, 5, 0, 13, 0, "stripped_birch_wood");
            c.setIfAir(3, 9, 3, "lantern[hanging=true]");
            c.setIfAir(3, 10, 3, "iron_chain");
            c.setIfAir(3, 11, 3, "stripped_birch_wood");
        }
        String[] crown = {"cherry_leaves", "oak_leaves", "orange_stained_glass", "spruce_leaves"};
        for (int x = -11; x <= 11; x++) {
            for (int z = -11; z <= 11; z++) {
                for (int y = 0; y <= 7; y++) {
                    double d = Math.pow(x / 11.0, 2) + Math.pow(z / 11.0, 2) + Math.pow((y - 2) / 5.0, 2);
                    if (d <= 1 && d > 0.55) {
                        int quadrant = x >= 0 ? (z < 0 ? 0 : 1) : (z >= 0 ? 2 : 3);
                        world.setIfAir(x, 12 + y, z, crown[quadrant]);
                    }
                }
            }
        }
        spawn(1);
    }

    private void pergola(Canvas c, int season) {
        String[] roof = {"cherry_slab", "bamboo_slab", "acacia_slab", "spruce_slab"};
        String[] post = {"cherry_log", "bamboo_block", "acacia_log", "spruce_log"};
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? -5 : 5;
            int z = i < 2 ? -4 : 1;
            c.fill(x, 1, z, x, 4, z, post[season]);
        }
        for (int x = -6; x <= 6; x++) {
            for (int z = -5; z <= 2; z++) {
                if (z % 2 == 0 || Math.abs(x) == 6) {
                    c.set(x, 5, z, roof[season]);
                }
            }
        }
        c.set(0, 4, -2, "lantern[hanging=true]");
        c.set(0, 5, -2, roof[season]);
    }

    // ---------------------------------------------------------------- 3. Clockwork Atrium

    private void clockwork() {
        use(Style.of("wall=bricks", "aged=granite", "trim=waxed_cut_copper", "pillar=waxed_copper_block", "plank=dark_oak_planks", "floor=polished_andesite",
                "roof=waxed_oxidized_cut_copper", "fence=dark_oak_fence", "glass=orange_stained_glass_pane", "glow=redstone_lamp[lit=true]", "accent=gold_block",
                "rail=iron_bars", "log=dark_oak_log"));
        int hx = 26;
        int hz = 34;
        for (int x = -hx; x <= hx; x++) {
            for (int z = -hz; z <= hz; z++) {
                boolean tile = Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0;
                world.set(x, 0, z, tile ? "waxed_cut_copper" : "polished_andesite");
                world.fill(x, -3, z, x, -1, z, "bricks");
            }
        }
        underside(world.at(0, -3, 0), 26, 18, "andesite", "waxed_weathered_copper");
        for (int y = 1; y <= 16; y++) {
            for (int x = -hx; x <= hx; x++) {
                for (int side = -1; side <= 1; side += 2) {
                    boolean window = Math.floorMod(x, 6) >= 2 && Math.floorMod(x, 6) <= 4 && y >= 3 && y <= 13 && y != 8;
                    world.set(x, y, side * hz, window ? "orange_stained_glass_pane" : y == 8 || y == 16 ? "waxed_cut_copper" : "bricks");
                }
            }
            for (int z = -hz; z <= hz; z++) {
                for (int side = -1; side <= 1; side += 2) {
                    boolean window = Math.floorMod(z, 6) >= 2 && Math.floorMod(z, 6) <= 4 && y >= 3 && y <= 13 && y != 8;
                    world.set(side * hx, y, z, window ? "orange_stained_glass_pane" : y == 8 || y == 16 ? "waxed_cut_copper" : "bricks");
                }
            }
        }
        // Barrel vault of glass on copper ribs.
        for (int z = -hz; z <= hz; z++) {
            for (int i = 0; i <= 120; i++) {
                double a = Math.PI * i / 120;
                int x = (int) Math.round(Math.cos(a) * hx);
                int y = 16 + (int) Math.round(Math.sin(a) * 12);
                world.set(x, y, z, Math.floorMod(z, 6) == 0 || Math.abs(z) == hz ? "waxed_copper_block" : "tinted_glass");
            }
            if (Math.abs(z) == hz) {
                for (int x = -hx + 1; x < hx; x++) {
                    int top = 16 + (int) Math.round(12 * Math.sqrt(1 - Math.pow(x / (double) hx, 2)));
                    world.fill(x, 17, z, x, top - 1, z, "bricks");
                }
            }
        }
        // Gallery on both long sides with a stair at each end.
        for (int side = -1; side <= 1; side += 2) {
            Canvas c = side < 0 ? world : world.rotate(2);
            c.fill(-hx + 1, 8, -hz + 1, -hx + 7, 8, hz - 1, "dark_oak_planks");
            c.fill(-hx + 7, 9, -hz + 9, -hx + 7, 9, hz - 1, "iron_bars");
            for (int z = -hz + 12; z <= hz - 4; z += 6) {
                c.fill(-hx + 7, 1, z, -hx + 7, 7, z, "waxed_copper_block");
                c.set(-hx + 4, 7, z, "lantern[hanging=true]");
            }
            for (int i = 0; i < 8; i++) {
                c.fill(-hx + 15 - i, i + 1, -hz + 2, -hx + 15 - i, i + 1, -hz + 4, "waxed_cut_copper");
                c.clear(-hx + 15 - i, i + 2, -hz + 2, -hx + 15 - i, i + 5, -hz + 4);
                c.fill(-hx + 15 - i, 1, -hz + 2, -hx + 15 - i, i, -hz + 4, "bricks");
            }
            arch.gear(c.at(-hx + 1, 20, 0).rotate(1), 6, "waxed_cut_copper", "gold_block");
            arch.gear(c.at(-hx + 2, 12, 11).rotate(1), 3, "waxed_weathered_cut_copper", "gold_block");
        }
        // Mechanical clock tower in the middle: four legs, so the spawn below stays open.
        for (int i = 0; i < 4; i++) {
            Canvas c = world.rotate(i);
            c.fill(5, 1, 5, 6, 14, 6, "waxed_copper_block");
            c.fill(-6, 14, 5, 6, 15, 6, "waxed_cut_copper");
            Canvas face = c.at(0, 19, -6);
            for (int x = -4; x <= 4; x++) {
                for (int y = -4; y <= 4; y++) {
                    double d = Math.hypot(x, y);
                    if (d <= 4.4) {
                        face.set(x, y, 0, d > 3.4 ? "gold_block" : "smooth_quartz");
                    }
                }
            }
            face.line(0, 0, -1, 0, 3, -1, "polished_blackstone");
            face.line(0, 0, -1, 2, 0, -1, "polished_blackstone");
            c.fill(-5, 15, -5, 5, 15, 5, "dark_oak_planks");
            for (int chain = 0; chain < 6; chain++) {
                c.setIfAir(3, 14 - chain, 3, chain == 5 ? "lantern[hanging=true]" : "iron_chain");
            }
        }
        world.disc(0, 0, 0, 5, "waxed_oxidized_cut_copper");
        world.ring(0, 0, 0, 5, 1, "gold_block");
        spawn(1);
        // Airship docks through the north and south doors.
        for (int i = 0; i < 4; i += 2) {
            Canvas c = world.rotate(i);
            c.clear(-2, 1, -hz, 2, 5, -hz);
            c.fill(-3, 0, -hz - 14, 3, 0, -hz, "dark_oak_planks");
            for (int z = hz + 1; z <= hz + 14; z++) {
                c.set(-3, 1, -z, "iron_bars");
                c.set(3, 1, -z, "iron_bars");
            }
            c.fill(-3, 1, -hz - 14, 3, 1, -hz - 14, "iron_bars");
            arch.airship(c.at(i == 0 ? 14 : -14, 1, -hz - 16).rotate(1), 30, i == 0 ? "red_wool" : "green_wool", "white_wool");
        }
        Canvas north = world.rotate(2);
        String[] left = {"classic", "duels", "doubles"};
        String[] right = {"squads", "mega", "modern"};
        for (int i = 0; i < 3; i++) {
            Canvas west = world.rotate(1);
            portal(west.at(-14 + i * 10, 0, 17), 2, 5, "waxed_copper_block", "orange_stained_glass");
            point(left[i], west, -14 + i * 10, 1, 15);
            Canvas east = world.rotate(3);
            portal(east.at(-14 + i * 10, 0, 17), 2, 5, "waxed_copper_block", "orange_stained_glass");
            point(right[i], east, -14 + i * 10, 1, 15);
        }
        shopStall(world.at(-9, 0, 28), "orange_wool");
        shopStall(world.at(9, 0, 28), "orange_wool");
        point("kit_shop", world, -9, 1, 28);
        point("cosmetics", world, 9, 1, 28);
        boards(north, 1, 24, "waxed_cut_copper", "black_concrete");
        point("leaderboards", north, 10, 1, 22);
        point("quests", north, -10, 1, 22);
        point("quick_play", world.rotate(2), 0, 1, 9);
        point("tutorial", world, 0, 1, 9);
    }

    // ---------------------------------------------------------------- 4. Trial Bastion Lobby

    private void trialBastion() {
        use(Style.of("wall=tuff_bricks", "aged=tuff", "trim=chiseled_tuff_bricks", "pillar=waxed_oxidized_cut_copper", "plank=spruce_planks", "floor=polished_tuff",
                "roof=tuff_brick", "fence=spruce_fence", "glass=waxed_copper_grate", "glow=waxed_oxidized_copper_bulb[lit=true]", "accent=waxed_copper_bulb[lit=true]",
                "rail=tuff_brick_wall", "log=spruce_log"));
        // The bastion is carved out of one rough rock mass.
        for (int x = -56; x <= 56; x++) {
            for (int z = -56; z <= 56; z++) {
                double edge = 54 + 2.5 * noise.fractal(x * 0.08, z * 0.08, 2);
                double d = Math.max(Math.max(Math.abs(x), Math.abs(z)), (Math.abs(x) + Math.abs(z)) * 0.74);
                if (d > edge) {
                    continue;
                }
                int top = 22 + (int) Math.round(4 * noise.fractal(x * 0.06 + 40, z * 0.06, 2) - Math.max(0, d - 44) * 0.8);
                int bottom = -8 - (int) Math.round(20 * Math.pow(1 - d / 57, 0.7));
                for (int y = bottom; y <= top; y++) {
                    world.set(x, y, z, noise.at(x * 0.1, y * 0.1, z * 0.1) > 0.3 ? "tuff" : "deepslate");
                }
            }
        }
        room(world, -17, -17, 17, 17, 0, 16);
        // Raised arrival terrace with wide stairs on every side.
        for (int layer = 0; layer < 3; layer++) {
            world.fill(-7 + layer, layer, -7 + layer, 7 - layer, layer + 1, 7 - layer, layer == 2 ? "polished_tuff" : "tuff_bricks");
        }
        world.walls(-5, 3, -5, 5, 3, 5, "chiseled_tuff_bricks");
        spawn(4);
        for (int i = 0; i < 4; i++) {
            Canvas c = world.rotate(i);
            for (int side = -1; side <= 1; side += 2) {
                c.fill(side * 13, 1, -13, side * 13, 15, -13, "waxed_oxidized_cut_copper");
                c.fill(side * 12, 15, -13, side * 12, 15, -13, "waxed_oxidized_cut_copper");
            }
            // Copper ribs under the ceiling.
            for (int k = 0; k <= 34; k++) {
                double a = Math.PI * k / 34;
                c.set((int) Math.round(Math.cos(a) * 16), 9 + (int) Math.round(Math.sin(a) * 7), -10, "waxed_copper_block");
            }
            c.set(0, 15, -10, "waxed_copper_bulb[lit=true]");
            hallway(c, 17, 30);
            room(c.at(0, 0, -40), -13, -10, 13, 10, 0, 9);
            c.clear(-2, 1, -31, 2, 5, -29);
            Canvas hall = c.at(0, 0, -40);
            for (int side = -1; side <= 1; side += 2) {
                hall.fill(side * 10, 1, -7, side * 10, 8, -7, "waxed_oxidized_cut_copper");
                hall.fill(side * 10, 1, 7, side * 10, 8, 7, "waxed_oxidized_cut_copper");
                hall.set(side * 9, 7, 0, "lantern[hanging=true]");
                hall.set(side * 9, 8, 0, "waxed_copper_grate");
            }
        }
        String[][] modes = {{"classic", "squads", "mega"}, {}, {}, {"duels", "modern", "doubles"}};
        for (int i : new int[] {0, 3}) {
            Canvas hall = world.rotate(i).at(0, 0, -40);
            for (int k = 0; k < 3; k++) {
                portal(hall.at((k - 1) * 7, 0, -9), 2, 5, "waxed_oxidized_copper", "cyan_stained_glass");
                point(modes[i][k], hall.rotate(2), (1 - k) * 7, 1, 6);
            }
        }
        Canvas treasury = world.rotate(1).at(0, 0, -40);
        for (int k = -2; k <= 2; k++) {
            treasury.fill(k * 5, 1, -9, k * 5, 1, -9, "chiseled_tuff_bricks");
            treasury.set(k * 5, 2, -9, k % 2 == 0 ? "vault[facing=south]" : "decorated_pot");
            treasury.set(k * 5, 4, -10, "waxed_copper_bulb[lit=true]");
        }
        treasury.fill(-1, 1, -1, 1, 1, 1, "chiseled_tuff_bricks");
        treasury.set(0, 2, 0, "heavy_core");
        point("kit_shop", treasury.rotate(2), 5, 1, 5);
        point("cosmetics", treasury.rotate(2), -5, 1, 5);
        point("tutorial", treasury.rotate(2), 0, 1, 5);
        Canvas chamber = world.rotate(2).at(0, 0, -40);
        boards(chamber.rotate(2), 1, 7, "waxed_oxidized_cut_copper", "tuff_bricks");
        point("leaderboards", chamber.rotate(2), 10, 1, 3);
        point("quests", chamber.rotate(2), -10, 1, 3);
        point("quick_play", world.rotate(2), 0, 1, 12);
    }

    private void room(Canvas c, int x1, int z1, int x2, int z2, int floor, int height) {
        c.fill(x1, floor, z1, x2, floor + height, z2, "tuff_bricks");
        c.clear(x1 + 1, floor + 1, z1 + 1, x2 - 1, floor + height - 1, z2 - 1);
        for (int x = x1 + 1; x < x2; x++) {
            for (int z = z1 + 1; z < z2; z++) {
                boolean line = Math.floorMod(x, 5) == 0 || Math.floorMod(z, 5) == 0;
                c.set(x, floor, z, line ? "chiseled_tuff_bricks" : "polished_tuff");
            }
        }
        for (int x = x1; x <= x2; x += 4) {
            c.fill(x, floor + 1, z1, x, floor + height, z1, "polished_tuff");
            c.fill(x, floor + 1, z2, x, floor + height, z2, "polished_tuff");
        }
    }

    private void hallway(Canvas c, int from, int to) {
        for (int z = from; z <= to; z++) {
            c.fill(-4, 0, -z, 4, 8, -z, "tuff_bricks");
            c.clear(-3, 1, -z, 3, 5, -z);
            c.clear(-2, 6, -z, 2, 6, -z);
            c.clear(-1, 7, -z, 1, 7, -z);
            c.fill(-3, 0, -z, 3, 0, -z, "polished_tuff");
            c.set(0, 0, -z, "waxed_oxidized_cut_copper");
            if (z % 5 == 0) {
                c.fill(-3, 1, -z, -3, 5, -z, "waxed_copper_block");
                c.fill(3, 1, -z, 3, 5, -z, "waxed_copper_block");
                c.set(-2, 6, -z, "waxed_copper_block");
                c.set(2, 6, -z, "waxed_copper_block");
                c.set(0, 7, -z, "waxed_copper_bulb[lit=true]");
            }
        }
    }

    // ---------------------------------------------------------------- 5. Aether Observatory

    private void observatory() {
        use(Style.of("wall=quartz_bricks", "aged=calcite", "trim=smooth_quartz", "pillar=quartz_pillar", "plank=birch_planks", "floor=smooth_quartz", "roof=smooth_quartz",
                "fence=birch_fence", "glass=light_blue_stained_glass_pane", "glow=sea_lantern", "accent=gold_block", "rail=diorite_wall", "log=birch_log"));
        cloud(world.at(0, -3, 0), 27, 5);
        underside(world.at(0, -1, 0), 18, 20, "calcite", "amethyst_block");
        world.disc(0, 0, 0, 22, "smooth_quartz");
        world.ring(0, 0, 0, 22, 1, "gold_block");
        // A star map inlaid in the floor.
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double b = a + Math.PI * 3 / 4;
            world.line((int) Math.round(Math.cos(a) * 17), 0, (int) Math.round(Math.sin(a) * 17), (int) Math.round(Math.cos(b) * 17), 0,
                    (int) Math.round(Math.sin(b) * 17), "light_blue_concrete");
            world.set((int) Math.round(Math.cos(a) * 17), 0, (int) Math.round(Math.sin(a) * 17), "sea_lantern");
        }
        world.disc(0, 0, 0, 3, "gold_block");
        world.disc(0, 0, 0, 2, "sea_lantern");
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8 + Math.PI / 16;
            arch.pillar(world, (int) Math.round(Math.cos(a) * 21), (int) Math.round(Math.sin(a) * 21), 8);
        }
        world.ring(0, 9, 0, 22, 2, "smooth_quartz");
        arch.dome(world.at(0, 9, 0), 21, "light_blue_stained_glass", "smooth_quartz");
        world.fill(0, 31, 0, 0, 36, 0, "gold_block");
        world.set(0, 37, 0, "sea_lantern");
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + 0.2;
            int length = 5 + i % 3 * 3;
            int x = (int) Math.round(Math.cos(a) * 9);
            int z = (int) Math.round(Math.sin(a) * 9);
            int top = 9 + (int) Math.floor(Math.sqrt(21 * 21 - x * x - z * z)) - 1;
            for (int k = 0; k < length; k++) {
                world.setIfAir(x, top - k, z, k == length - 1 ? "pearlescent_froglight" : "iron_chain");
            }
        }
        spawn(1);
        for (int i = 0; i < 4; i++) {
            Canvas c = world.rotate(i);
            causeway(c, 3, 21, 38);
            Canvas tower = c.at(0, 0, -48);
            cloud(tower.at(0, -3, 0), 17, 4);
            underside(tower.at(0, -1, 0), 10, 12, "calcite", "amethyst_block");
            tower.disc(0, 0, 0, 12, "smooth_quartz");
            tower.ring(0, 0, 0, 12, 1, "gold_block");
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4 + Math.PI / 8;
                arch.pillar(tower, (int) Math.round(Math.cos(a) * 11), (int) Math.round(Math.sin(a) * 11), 7);
            }
            tower.ring(0, 8, 0, 12, 2, "smooth_quartz");
            arch.dome(tower.at(0, 8, 0), 11, "white_stained_glass", "gold_block");
            tower.set(0, 18, 0, "sea_lantern");
            for (int k = 0; k < 3; k++) {
                Canvas star = c.at(30 + k * 6, 12 + k * 7, -34 + k * 5);
                star.set(0, 0, 0, "sea_lantern");
                for (int d = 0; d < 4; d++) {
                    star.rotate(d).set(1, 0, 0, "end_rod[facing=east]");
                }
                star.set(0, 1, 0, "end_rod[facing=up]");
                star.set(0, -1, 0, "end_rod[facing=down]");
            }
            cloud(c.at(38, -8, -38), 9, 4);
            arch.crystal(c.at(38, -5, -38), 10, 3, 0.15, 0.1, "amethyst_block", "purple_stained_glass");
            arch.crystal(c.at(15, 1, -12).at(0, -1, 0), 4, 1, 0, 0, "amethyst_block", "amethyst_block");
        }
        railRing(world, 22, "diorite_wall", 3);
        String[][] rooms = {{"classic", "squads", "mega"}, {"kit_shop", "cosmetics", "tutorial"}, {"leaderboards", "quests"}, {"duels", "modern", "doubles"}};
        for (int i = 0; i < 4; i++) {
            Canvas look = world.rotate(i).at(0, 0, -48).rotate(2);
            for (int k = 0; k < rooms[i].length; k++) {
                int x = rooms[i].length == 2 ? (k == 0 ? 8 : -8) : (1 - k) * 6;
                int z = rooms[i].length == 2 ? 1 : k == 1 ? 8 : 6;
                point(rooms[i][k], look, x, 1, z);
                look.set(x, 0, z, "gold_block");
            }
        }
        boards(world.rotate(2).at(0, 0, -48).rotate(2), 1, 6, "smooth_quartz", "blue_concrete");
        arch.telescope(world.rotate(1).at(0, 0, -48), 15);
        point("quick_play", world.rotate(2), 0, 1, 12);
    }

    private void cloud(Canvas c, int radius, int height) {
        for (int x = -radius - 3; x <= radius + 3; x++) {
            for (int z = -radius - 3; z <= radius + 3; z++) {
                double wobble = radius * (0.92 + 0.14 * noise.fractal(c.worldX(x, z) * 0.14, c.worldZ(x, z) * 0.14, 2));
                double d = Math.hypot(x, z) / wobble;
                if (d > 1) {
                    continue;
                }
                int h = (int) Math.round(height * Math.sqrt(1 - d * d));
                for (int y = -h; y <= Math.min(1, h / 2); y++) {
                    c.setIfAir(x, y, z, d > 0.93 ? "white_stained_glass" : "white_wool");
                }
            }
        }
    }
}
