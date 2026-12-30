package com.mineplexbridges.generator.maps;

import com.mineplexbridges.generator.BridgeStyle;
import com.mineplexbridges.generator.BridgeStyle.Form;
import com.mineplexbridges.generator.IslandContext;
import com.mineplexbridges.generator.Layout;
import com.mineplexbridges.generator.MapSpec;
import com.mineplexbridges.generator.MapSpec.Hazard;
import com.mineplexbridges.generator.arch.Flora;
import com.mineplexbridges.generator.arch.Flora.Tree;
import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.arch.StructureGenerator.Roof;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.Canvas;

import java.util.List;

/** Ten original maps in the spirit of the classic game. None of them reproduces a historical Mineplex map. */
final class ClassicMaps {

    private ClassicMaps() {
    }

    static List<MapSpec> all() {
        return List.of(forestKingdom(), frozenFrontier(), desertRuins(), jungleExpedition(), pirateIslands(),
                mushroomValley(), mountainStronghold(), ancientKingdom(), wildWest(), lostCivilization());
    }

    private static MapSpec forestKingdom() {
        return new MapSpec("forest_kingdom", "Forest Kingdom", "FOREST", true)
                .layout(Layout.CROSS)
                .style(Style.of("path=dirt_path", "wall=stone_bricks", "aged=mossy_stone_bricks", "trim=polished_andesite", "pillar=stripped_oak_log",
                        "roof=dark_oak", "accent=gold_block", "shore=grass_block"))
                .shape(a -> 0.9 + 0.08 * Math.cos(3 * a))
                .profile((x, z, d, n) -> 4 + 3 * n + 5 * Math.max(0, z - 0.2))
                .centerProfile((x, z, d, n) -> 6 + n)
                .bridge(BridgeStyle.STONE_ARCH)
                .trees(Tree.OAK, Tree.BIRCH, Tree.OAK, Tree.DARK_OAK)
                .plants(0.22, "short_grass", "fern", "poppy", "dandelion", "oxeye_daisy", "sweet_berry_bush[age=3]")
                .caves("moss_block", "mossy_cobblestone")
                .island(ctx -> {
                    MapKit.stronghold(ctx, ctx.on("LANDMARK"), Roof.BATTLEMENT);
                    if (ctx.large()) {
                        ctx.arch().house(ctx.on("VILLAGE").at(0, 0, -4), 4, 8, 4);
                        brook(ctx);
                    }
                    ctx.arch().arch(ctx.outward("GATE0").at(0, 0, 1), 3, 5, 2);
                    MapKit.lampsAlongPaths(ctx, 6);
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(11, 5);
                    if (half >= 10) {
                        ctx.arch().keep(core, half, 14, Roof.CONE, true);
                        MapKit.corners(ctx, half - 2, 1, "rare");
                        ctx.chest(core, 0, 1, 0, "epic");
                        core.set(2, 1, 0, "enchanting_table");
                    } else {
                        ctx.arch().temple(core, half, half, 6);
                        MapKit.corners(ctx, half - 2, 2, "rare");
                        core.set(0, 2, 0, "enchanting_table");
                    }
                    MapKit.field(ctx, ctx.scale(16, 7), ctx.scale(16, 7), "common");
                });
    }

    /** A short stream that ends in a waterfall over the back edge of the island. */
    private static void brook(IslandContext ctx) {
        int r = ctx.radius();
        for (int i = 0; i < r / 2; i++) {
            double t = i / (r / 2.0);
            int x = (int) Math.round(-ctx.slot("GATE0").x() * (0.55 + 0.5 * t) + Math.sin(t * 6) * 3);
            int z = (int) Math.round(-ctx.slot("GATE0").z() * (0.55 + 0.5 * t) + Math.cos(t * 5) * 2);
            for (int w = 0; w <= 1; w++) {
                if (ctx.field().isLand(x + w, z) && !ctx.field().isReserved(x + w, z)) {
                    ctx.canvas().set(x + w, ctx.ground(x + w, z), z, "gravel");
                    ctx.canvas().set(x + w, ctx.ground(x + w, z) + 1, z, "moss_carpet");
                }
            }
        }
    }

    private static MapSpec frozenFrontier() {
        return new MapSpec("frozen_frontier", "Frozen Frontier", "ICE", true)
                .layout(Layout.DIAGONAL)
                .style(Style.of("surface=snow_block", "soil=dirt", "shore=snow_block", "path=packed_ice", "wall=deepslate_bricks", "aged=cracked_deepslate_bricks",
                        "trim=polished_diorite", "pillar=stripped_spruce_log", "plank=spruce_planks", "floor=spruce_planks", "roof=spruce", "fence=spruce_fence",
                        "lamp=soul_lantern", "glow=sea_lantern", "accent=blue_ice", "log=spruce_log"))
                .shape(a -> 0.88 + 0.1 * Math.cos(2 * a + 0.6))
                .profile((x, z, d, n) -> 4 + 2 * n + 26 * Math.pow(Math.max(0, z + 0.1 - Math.abs(x) * 0.5), 1.3))
                .centerProfile((x, z, d, n) -> 4 + 9 * Math.exp(-Math.pow((d - 0.62) / 0.1, 2)) * (n > -0.1 ? 1 : 0))
                .bridge(new BridgeStyle(Form.SAG, "spruce_planks", "spruce_slab", "stripped_spruce_wood", "spruce_fence", "spruce_planks", "soul_lantern"))
                .trees(Tree.SPRUCE, Tree.PINE)
                .plants(0.05, "fern", "sweet_berry_bush[age=3]")
                .caves("packed_ice", "blue_ice").snow().crop("potatoes[age=7]")
                .animals("SHEEP", "SHEEP", "COW", "RABBIT", "RABBIT")
                .slots(MapKit.slots("LANDMARK", 75, 0.52, "FARM", -52, 0.56, "MINE", -110, 0.52, "MINE2", 150, 0.5, "VILLAGE", 0, 0.45, "SPAWN", 180, 0.06))
                .island(ctx -> {
                    ctx.arch().roundTower(ctx.on("LANDMARK"), ctx.scale(6, 3), ctx.scale(20, 11), Roof.CONE);
                    if (ctx.large()) {
                        igloo(ctx, ctx.on("VILLAGE"), 5);
                    }
                    ctx.scatter(ctx.scale(9, 3), 2, 0.85, c -> ctx.arch().spike(c, 5 + ctx.random().nextInt(9), 2.2, "packed_ice", "blue_ice"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(12, 5);
                    ctx.arch().roundPlatform(core, r, 2);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().crystal(side.at(r - 3, 0, r - 3), ctx.scale(13, 6), 3, -0.25, -0.25, "blue_ice", "packed_ice");
                    });
                    ctx.arch().crystal(core.at(0, 5, 0), ctx.scale(16, 8), 3, 0, 0, "sea_lantern", "blue_ice");
                    core.fill(-1, 2, -1, 1, 4, 1, "packed_ice");
                    MapKit.ring(ctx, 3, 2, "rare");
                    core.set(3, 2, 3, "enchanting_table");
                    MapKit.field(ctx, 0, ctx.scale(17, 8), "common");
                    MapKit.field(ctx, ctx.scale(12, 6) + 3, ctx.scale(12, 6) - 2, "uncommon");
                });
    }

    private static void igloo(IslandContext ctx, Canvas c, int radius) {
        ctx.arch().dome(c, radius, "snow_block", "packed_ice");
        c.disc(0, 0, 0, radius - 1, "spruce_planks");
        c.clear(0, 1, -radius, 0, 2, -radius + 1);
        c.set(2, 1, 2, "furnace[facing=north]");
        c.set(-2, 1, 2, "crafting_table");
        c.set(0, 1, 3, "red_carpet");
        c.set(0, radius - 1, 0, "soul_lantern[hanging=true]");
    }

    private static MapSpec desertRuins() {
        return new MapSpec("desert_ruins", "Desert Ruins", "DESERT", true)
                .layout(Layout.TWIN)
                .style(Style.of("surface=sand", "soil=sandstone", "shore=sand", "path=smooth_sandstone", "wall=sandstone", "aged=chiseled_sandstone",
                        "trim=cut_sandstone", "pillar=sandstone_wall", "plank=acacia_planks", "floor=smooth_sandstone", "roof=smooth_sandstone",
                        "fence=acacia_fence", "glow=ochre_froglight", "accent=orange_terracotta", "log=acacia_log", "glass=orange_stained_glass_pane"))
                .shape(a -> 0.93 - 0.06 * Math.pow(Math.sin(2 * a), 2))
                .profile((x, z, d, n) -> 4 + 2.4 * Math.sin(x * 7 + n * 2) + 2 * n)
                .centerProfile((x, z, d, n) -> 4 + n)
                .bridge(new BridgeStyle(Form.HUMPS, "cut_sandstone", "sandstone_slab", "chiseled_sandstone", "sandstone_wall", "sandstone", "lantern"))
                .trees(Tree.PALM, Tree.ACACIA)
                .plants(0.05, "dead_bush", "short_dry_grass", "tall_dry_grass")
                .caves("orange_terracotta", "chiseled_red_sandstone").crop("beetroots[age=3]")
                .animals("CAMEL", "RABBIT", "COW", "COW", "CHICKEN")
                .slots(MapKit.slots("LANDMARK", 180, 0.56, "SPAWN", 0, 0.18, "MINE", 90, 0.5, "MINE2", -90, 0.5, "VILLAGE", -130, 0.62, "FARM", 130, 0.62))
                .island(ctx -> {
                    ctx.arch().ziggurat(ctx.on("LANDMARK"), ctx.scale(10, 5), 2, ctx.scale(4, 2));
                    if (ctx.large()) {
                        Canvas c = ctx.on("VILLAGE");
                        for (int i = 0; i < 6; i++) {
                            double a = i * Math.PI / 3;
                            ctx.arch().brokenPillar(c, (int) Math.round(Math.cos(a) * 6), (int) Math.round(Math.sin(a) * 6), 4 + i % 4 * 2);
                        }
                        c.set(0, 1, 0, "smooth_sandstone");
                        c.set(0, 2, 0, "decorated_pot");
                    }
                    for (String gate : List.of("GATE0", "GATE1")) {
                        obelisk(ctx.outward(gate).at(4, 0, 2), ctx.scale(9, 5));
                        obelisk(ctx.outward(gate).at(-4, 0, 2), ctx.scale(9, 5));
                    }
                    ctx.scatter(ctx.scale(10, 3), 1, 0.85, c -> c.fill(0, 1, 0, 0, 2 + ctx.random().nextInt(2), 0, "cactus"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(14, 7);
                    ctx.arch().ziggurat(core, half, 2, ctx.scale(5, 3));
                    int top = 2 * ctx.scale(5, 3);
                    core.set(0, top, 0, "enchanting_table");
                    MapKit.corners(ctx, 2, top, "rare");
                    MapKit.field(ctx, ctx.scale(19, 9), ctx.scale(7, 3), "common");
                    MapKit.field(ctx, ctx.scale(17, 8), -ctx.scale(17, 8), "uncommon");
                });
    }

    private static void obelisk(Canvas c, int height) {
        c.foundation(0, -1, 0, 10, "sandstone");
        c.fill(-1, 0, -1, 1, 1, 1, "cut_sandstone");
        c.fill(0, 2, 0, 0, height, 0, "chiseled_sandstone");
        c.set(0, height + 1, 0, "gold_block");
    }

    private static MapSpec jungleExpedition() {
        return new MapSpec("jungle_expedition", "Jungle Expedition", "JUNGLE", true)
                .layout(Layout.PINWHEEL)
                .style(Style.of("path=coarse_dirt", "wall=mossy_stone_bricks", "aged=mossy_cobblestone", "trim=chiseled_stone_bricks", "pillar=stripped_jungle_log",
                        "plank=jungle_planks", "floor=jungle_planks", "roof=jungle", "fence=bamboo_fence", "accent=emerald_block", "log=jungle_log", "leaves=jungle_leaves",
                        "glow=verdant_froglight", "shore=coarse_dirt"))
                .shape(a -> 0.86 + 0.1 * Math.sin(5 * a))
                .profile((x, z, d, n) -> 5 + 5 * n + (x < -0.1 ? 6 : 0) * Math.min(1, Math.max(0, z + 0.3)))
                .centerProfile((x, z, d, n) -> 6 + 3 * n)
                .bridge(new BridgeStyle(Form.SAG, "bamboo_planks", "bamboo_slab", "stripped_jungle_wood", "bamboo_fence", "jungle_planks", ""))
                .trees(Tree.JUNGLE, Tree.OAK, Tree.JUNGLE, Tree.MANGROVE)
                .plants(0.45, "fern", "short_grass", "bush", "large_fern[half=lower]", "blue_orchid", "short_grass")
                .caves("moss_block", "rooted_dirt").crop("melon")
                .animals("PIG", "PIG", "CHICKEN", "CHICKEN", "PARROT")
                .slots(MapKit.slots("LANDMARK", 160, 0.55, "VILLAGE", -60, 0.55, "FARM", 95, 0.56, "MINE", -110, 0.6, "MINE2", -160, 0.46))
                .island(ctx -> {
                    Canvas c = ctx.on("LANDMARK");
                    ctx.arch().ziggurat(c, ctx.scale(9, 5), 3, ctx.scale(3, 2));
                    int top = 3 * ctx.scale(3, 2);
                    ctx.arch().waterfall(c.at(-1, top - 1, -3), 3, 0);
                    if (ctx.large()) {
                        stilts(ctx, ctx.on("VILLAGE"));
                    }
                    ctx.scatter(ctx.scale(5, 2), 2, 0.8, s -> ctx.arch().statue(s, 1));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(12, 6);
                    ctx.arch().platform(core, r, r, 2);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().statue(side.at(r - 3, 0, -r + 3), ctx.scale(2, 1));
                        ctx.arch().arch(side.at(0, 0, -r + 1), 2, 5, 2);
                    });
                    Flora.giantMushroom(core.at(0, 2, 0), ctx.random(), ctx.scale(12, 7), 1, false);
                    for (int i = 0; i < 4; i++) {
                        Flora.tree(core.rotate(i).at(3, 2, 3), Tree.JUNGLE, ctx.random());
                    }
                    MapKit.ring(ctx, 5, 2, "rare");
                    core.set(2, 2, 0, "enchanting_table");
                    MapKit.field(ctx, ctx.scale(20, 9), 0, "common");
                });
    }

    private static void stilts(IslandContext ctx, Canvas c) {
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? -4 : 4;
            int z = i < 2 ? -3 : 4;
            c.foundation(x, 0, z, 10, "stripped_jungle_log");
            c.fill(x, 1, z, x, 3, z, "stripped_jungle_log");
        }
        ctx.arch().house(c.at(0, 4, -3), 4, 8, 4);
        for (int i = 0; i < 4; i++) {
            c.fill(-1, 1, -8 + i, 1, i + 1, -8 + i, "jungle_planks");
        }
    }

    private static MapSpec pirateIslands() {
        return new MapSpec("pirate_islands", "Pirate Islands", "PIRATE", true)
                .layout(Layout.STEPPING)
                .style(Style.of("path=sandstone", "shore=sand", "wall=cobblestone", "aged=mossy_cobblestone", "trim=stripped_spruce_wood", "pillar=spruce_log",
                        "plank=spruce_planks", "floor=spruce_planks", "roof=dark_oak", "fence=spruce_fence", "accent=black_wool", "log=spruce_log"))
                .shape(a -> 0.8 + 0.16 * Math.cos(a - 0.7) * Math.cos(a - 0.7))
                .profile((x, z, d, n) -> 3 + 2 * n + 12 * Math.exp(-(Math.pow(x + 0.35, 2) + Math.pow(z - 0.35, 2)) / 0.06))
                .centerProfile((x, z, d, n) -> 4 + 2 * n)
                .bridge(new BridgeStyle(Form.FLAT, "spruce_planks", "spruce_slab", "stripped_dark_oak_wood", "spruce_fence", "spruce_log", "lantern"))
                .trees(Tree.PALM)
                .plants(0.12, "short_grass", "fern", "bush")
                .caves("sandstone", "prismarine")
                .animals("PIG", "PIG", "CHICKEN", "CHICKEN", "COW")
                .slots(MapKit.slots("LANDMARK", 60, 0.5, "FARM", -60, 0.55, "MINE", -125, 0.58, "MINE2", 175, 0.62, "VILLAGE", 120, 0.6))
                .island(ctx -> {
                    ctx.arch().roundTower(ctx.on("LANDMARK"), ctx.scale(5, 3), ctx.scale(16, 10), Roof.BATTLEMENT);
                    if (ctx.large()) {
                        ctx.arch().house(ctx.on("VILLAGE").at(0, 0, -4), 5, 8, 4);
                    }
                    int r = ctx.radius();
                    Canvas dock = ctx.canvas().at(r - 4, 65, 6);
                    dock.fill(-4, 0, -1, 12, 0, 1, "spruce_planks");
                    for (int x = -2; x <= 12; x += 4) {
                        dock.foundation(x, -1, -1, 12, "spruce_log");
                        dock.foundation(x, -1, 1, 12, "spruce_log");
                    }
                    if (ctx.size().ordinal() >= 1) {
                        // Moored outside the island's walkable area; the sail carries the team colour.
                        ctx.arch().ship(ctx.canvas().at(r - 1, 63, -8), ctx.scale(20, 12), "spruce_planks", "spruce_slab[type=top]", "spruce_log", "lime_wool");
                    }
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    ctx.arch().roundPlatform(core, ctx.scale(13, 7), 2);
                    ctx.arch().ship(core.at(0, ctx.scale(5, 5), 0), ctx.scale(28, 14), "dark_oak_planks", "spruce_planks", "dark_oak_log", "black_wool");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y(), 0);
                        side.foundation(ctx.scale(9, 4), 1, ctx.scale(9, 4), 4, "cobblestone");
                        side.fill(ctx.scale(9, 4), 2, ctx.scale(9, 4), ctx.scale(9, 4), 6, ctx.scale(9, 4), "spruce_log");
                        side.set(ctx.scale(9, 4), 7, ctx.scale(9, 4), "lantern");
                    });
                    MapKit.ring(ctx, ctx.scale(10, 5), 2, "rare");
                    core.set(ctx.scale(8, 4), 2, 2, "enchanting_table");
                    MapKit.field(ctx, ctx.scale(19, 9), ctx.scale(5, 3), "common");
                    MapKit.field(ctx, ctx.scale(16, 7), ctx.scale(16, 7), "uncommon");
                });
    }

    private static MapSpec mushroomValley() {
        return new MapSpec("mushroom_valley", "Mushroom Valley", "MUSHROOM", true)
                .layout(Layout.RING)
                .style(Style.of("surface=mycelium", "path=packed_mud", "shore=mycelium", "wall=mud_bricks", "aged=packed_mud", "trim=mushroom_stem", "pillar=mushroom_stem",
                        "plank=birch_planks", "floor=birch_planks", "roof=mangrove", "fence=birch_fence", "glow=shroomlight", "accent=red_mushroom_block", "log=birch_log",
                        "glass=pink_stained_glass_pane"))
                .shape(a -> 0.95)
                .profile((x, z, d, n) -> 10 - 8 * Math.exp(-(x * x + z * z) / 0.22) + 3 * n)
                .centerProfile((x, z, d, n) -> 4 + 2 * n)
                .bridge(new BridgeStyle(Form.ARCH, "mushroom_stem", "mud_brick_slab", "red_mushroom_block", "mud_brick_wall", "brown_mushroom_block", "shroomlight"))
                .trees(Tree.BIRCH, Tree.OAK)
                .plants(0.25, "red_mushroom", "brown_mushroom", "crimson_fungus", "warped_fungus", "brown_mushroom")
                .caves("mycelium", "shroomlight").crop("wheat[age=7]")
                .animals("MOOSHROOM", "MOOSHROOM", "MOOSHROOM", "SHEEP", "CHICKEN")
                .island(ctx -> {
                    Canvas c = ctx.on("LANDMARK");
                    toadstool(ctx, c, ctx.scale(6, 3), ctx.scale(9, 6), true);
                    if (ctx.large()) {
                        toadstool(ctx, ctx.on("VILLAGE"), 4, 6, false);
                    }
                    ctx.scatter(ctx.scale(12, 4), 3, 0.85, s -> Flora.giantMushroom(s.at(0, 1, 0), ctx.random(), 5 + ctx.random().nextInt(9),
                            3 + ctx.random().nextInt(3), ctx.random().nextBoolean()));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    ctx.arch().roundPlatform(core, ctx.scale(11, 5), 2);
                    Flora.giantMushroom(core.at(0, 2, 0), ctx.random(), ctx.scale(17, 9), ctx.scale(13, 6), true);
                    ctx.fourfold(c -> Flora.giantMushroom(c.at(ctx.scale(12, 6), ctx.slot("CORE").y() + 1, ctx.scale(12, 6)), ctx.random(),
                            ctx.scale(9, 5), ctx.scale(6, 3), false));
                    MapKit.ring(ctx, 4, 2, "rare");
                    core.set(3, 2, 3, "enchanting_table");
                    MapKit.field(ctx, ctx.scale(20, 10), ctx.scale(6, 3), "common");
                    MapKit.field(ctx, ctx.scale(6, 3), ctx.scale(17, 8), "uncommon");
                });
    }

    /** A furnished house inside a mushroom. */
    private static void toadstool(IslandContext ctx, Canvas c, int radius, int height, boolean red) {
        c.foundation(-radius, -1, -radius, radius, radius, 10, "packed_mud");
        for (int y = 0; y <= height; y++) {
            c.disc(0, y, 0, radius, y == 0 ? "birch_planks" : "air");
            if (y > 0) {
                c.ring(0, y, 0, radius, 1.1, "mushroom_stem");
            }
        }
        Canvas cap = c.at(0, height, 0);
        String block = red ? "red_mushroom_block" : "brown_mushroom_block";
        for (int y = 0; y <= radius; y++) {
            double r = (radius + 3) * Math.sqrt(1 - Math.pow(y / (radius + 1.0), 2));
            cap.ring(0, y, 0, r, 2.4, block);
        }
        cap.disc(0, radius, 0, 3.5, block);
        c.clear(0, 1, -radius, 0, 2, -radius);
        c.set(radius - 1, 2, 0, "air");
        c.set(radius, 2, 0, ctx.style().glass());
        c.set(-radius, 2, 0, ctx.style().glass());
        c.set(1, 1, radius - 2, "crafting_table");
        c.set(-1, 1, radius - 2, "furnace[facing=north]");
        c.set(0, height, 0, "shroomlight");
    }

    private static MapSpec mountainStronghold() {
        return new MapSpec("mountain_stronghold", "Mountain Stronghold", "MOUNTAIN", true)
                .hazard(Hazard.VOID)
                .layout(Layout.CROSS)
                .style(Style.of("path=gravel", "wall=stone_bricks", "aged=cobblestone", "trim=andesite", "pillar=polished_andesite", "plank=spruce_planks",
                        "floor=polished_andesite", "roof=cobbled_deepslate", "fence=spruce_fence", "accent=iron_block", "log=spruce_log"))
                .shape(a -> 0.84 + 0.1 * Math.cos(4 * a))
                .profile((x, z, d, n) -> 4 + 3 * n + 30 * Math.exp(-(Math.pow(x + 0.25, 2) + Math.pow(z - 0.62, 2)) / 0.09) + 16 * Math.exp(-(Math.pow(x - 0.62, 2) + Math.pow(z - 0.3, 2)) / 0.04))
                .centerProfile((x, z, d, n) -> 9 - 5 * Math.max(0, d - 0.45) / 0.55 + n)
                .bridge(new BridgeStyle(Form.FLAT, "polished_andesite", "polished_andesite_slab", "stone_bricks", "andesite_wall", "cobblestone", "lantern"))
                .trees(Tree.SPRUCE, Tree.PINE, Tree.BIRCH)
                .plants(0.12, "short_grass", "fern", "cornflower", "azure_bluet")
                .caves("dripstone_block", "calcite")
                .animals("GOAT", "SHEEP", "SHEEP", "COW", "CHICKEN")
                .slots(MapKit.slots("SPAWN", 0, 0.22, "LANDMARK", -80, 0.5, "MINE", 175, 0.32, "MINE2", 80, 0.42, "FARM", 42, 0.62, "VILLAGE", -130, 0.6))
                .island(ctx -> {
                    MapKit.stronghold(ctx, ctx.on("LANDMARK"), Roof.CONE);
                    if (ctx.large()) {
                        ctx.arch().squareTower(ctx.on("VILLAGE"), 3, 16, Roof.PYRAMID);
                    }
                    Canvas gate = ctx.outward("GATE0").at(0, 0, 2);
                    if (ctx.large()) {
                        ctx.arch().gatehouse(gate, 3, 7, Roof.BATTLEMENT);
                    } else {
                        ctx.arch().arch(gate, 2, 4, 2);
                    }
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(10, 5);
                    if (half >= 10) {
                        ctx.arch().keep(core, half, 18, Roof.BATTLEMENT, true);
                        MapKit.corners(ctx, half - 2, 1, "rare");
                        ctx.chest(core, 0, 10, 0, "epic");
                        core.set(0, 1, 0, "enchanting_table");
                    } else {
                        ctx.arch().temple(core, half, half, 5);
                        MapKit.corners(ctx, half - 2, 2, "rare");
                        core.set(0, 2, 0, "enchanting_table");
                    }
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(12, 5), "common");
                });
    }

    private static MapSpec ancientKingdom() {
        return new MapSpec("ancient_kingdom", "Ancient Kingdom", "ANCIENT", true)
                .hazard(Hazard.VOID)
                .layout(Layout.TWIN)
                .style(Style.of("path=smooth_quartz", "wall=calcite", "aged=diorite", "trim=quartz_bricks", "pillar=quartz_pillar", "plank=birch_planks",
                        "floor=polished_diorite", "roof=waxed_oxidized_cut_copper", "fence=birch_fence", "accent=gold_block", "log=birch_log", "glow=pearlescent_froglight",
                        "glass=light_blue_stained_glass_pane"))
                .shape(a -> 0.94 - 0.1 * Math.pow(Math.abs(Math.sin(2 * a)), 3))
                .profile((x, z, d, n) -> Math.round((4 + 9 * Math.max(0, z + 0.1)) / 3) * 3 + 0.8 * n)
                .centerProfile((x, z, d, n) -> Math.round((10 - 7 * d) / 2) * 2)
                .bridge(new BridgeStyle(Form.ARCH, "polished_diorite", "polished_diorite_slab", "quartz_bricks", "diorite_wall", "calcite", "end_rod"))
                .trees(Tree.FLOWERING, Tree.BIRCH, Tree.OAK)
                .plants(0.2, "short_grass", "white_tulip", "allium", "cornflower", "short_grass")
                .caves("calcite", "smooth_quartz")
                .animals("SHEEP", "SHEEP", "SHEEP", "COW", "CHICKEN")
                .slots(MapKit.slots("LANDMARK", 180, 0.6, "SPAWN", 0, 0.12, "VILLAGE", 95, 0.6, "FARM", -95, 0.6, "MINE", 130, 0.66, "MINE2", -130, 0.66))
                .island(ctx -> {
                    ctx.arch().temple(ctx.on("LANDMARK"), ctx.scale(9, 3), ctx.scale(6, 3), ctx.scale(8, 4));
                    if (ctx.large()) {
                        Canvas forum = ctx.on("VILLAGE");
                        forum.disc(0, 0, 0, 7, "polished_diorite");
                        for (int i = 0; i < 8; i++) {
                            double a = i * Math.PI / 4;
                            ctx.arch().pillar(forum, (int) Math.round(Math.cos(a) * 7), (int) Math.round(Math.sin(a) * 7), i % 3 == 0 ? 4 : 7);
                        }
                        ctx.arch().statue(forum, 1);
                    }
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(12, 6);
                    ctx.arch().temple(core, half, half, ctx.scale(10, 6));
                    ctx.arch().dome(core.at(0, ctx.scale(10, 6) + 6 + half / 2, 0), ctx.scale(7, 4), "waxed_oxidized_cut_copper", "gold_block");
                    MapKit.corners(ctx, half - 3, 2, "rare");
                    ctx.chest(core, 0, 2, 0, "epic");
                    core.set(2, 2, 2, "enchanting_table");
                    MapKit.field(ctx, 0, ctx.scale(20, 10), "common");
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(17, 8), "uncommon");
                });
    }

    private static MapSpec wildWest() {
        return new MapSpec("wild_west", "Wild West", "WESTERN", true)
                .hazard(Hazard.VOID)
                .layout(Layout.CROSS)
                .style(Style.of("surface=red_sand", "soil=red_sandstone", "shore=red_sand", "path=coarse_dirt", "wall=cobblestone", "aged=stone", "trim=stripped_oak_wood",
                        "pillar=oak_log", "plank=oak_planks", "floor=spruce_planks", "roof=spruce", "accent=hay_block", "log=oak_log"))
                .strata("terracotta", "orange_terracotta", "terracotta", "brown_terracotta", "white_terracotta", "orange_terracotta")
                .shape(a -> 0.9 + 0.05 * Math.cos(6 * a))
                .profile((x, z, d, n) -> 4 + (Math.abs(x) > 0.42 && z > -0.45 ? 13 : 0) * (n > -0.45 ? 1 : 0.4) + n)
                .centerProfile((x, z, d, n) -> 5)
                .bridge(new BridgeStyle(Form.FLAT, "oak_planks", "oak_slab", "stripped_oak_wood", "oak_fence", "oak_log", "lantern"))
                .trees(Tree.DEAD, Tree.ACACIA, Tree.OAK)
                .plants(0.07, "dead_bush", "short_dry_grass", "tall_dry_grass")
                .caves("raw_copper_block", "orange_terracotta")
                .animals("COW", "COW", "HORSE", "PIG", "CHICKEN")
                .slots(MapKit.slots("SPAWN", 0, 0.1, "MINE", 180, 0.62, "VILLAGE", 90, 0.27, "LANDMARK", 140, 0.45, "FARM", -90, 0.27, "MINE2", -140, 0.45))
                .island(ctx -> {
                    Canvas c = ctx.on("LANDMARK");
                    ctx.arch().house(c.at(0, 0, -ctx.scale(4, 2)), ctx.scale(5, 2), ctx.scale(10, 5), 5);
                    if (ctx.large()) {
                        Canvas shop = ctx.on("VILLAGE");
                        ctx.arch().house(shop.at(0, 0, -3), 4, 7, 4);
                        shop.fill(-4, 6, -4, 4, 9, -4, "oak_planks");
                        waterTower(ctx, ctx.on("MINE2").at(5, 0, 5));
                    }
                    ctx.arch().mineHead(ctx.on("MINE").at(0, 0, 0), ctx.scale(11, 7));
                    ctx.scatter(ctx.scale(12, 3), 1, 0.85, s -> s.fill(0, 1, 0, 0, 2 + ctx.random().nextInt(2), 0, "cactus"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(11, 5);
                    core.disc(0, 0, 0, r, "coarse_dirt");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(ctx.scale(11, 5), ctx.slot("CORE").y(), ctx.scale(11, 5) - 3);
                        if (ctx.large()) {
                            ctx.arch().house(side.rotate(3).at(3, 0, 0), 4, 8, 5);
                        }
                    });
                    waterTower(ctx, core);
                    MapKit.ring(ctx, 4, 1, "rare");
                    core.set(-3, 1, 3, "enchanting_table");
                    MapKit.field(ctx, 0, ctx.scale(19, 9), "common");
                    MapKit.field(ctx, ctx.scale(8, 4), ctx.scale(18, 8), "uncommon");
                });
    }

    private static void waterTower(IslandContext ctx, Canvas c) {
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? -2 : 2;
            int z = i < 2 ? -2 : 2;
            c.foundation(x, 0, z, 10, "oak_log");
            c.fill(x, 1, z, x, 7, z, "oak_log");
        }
        c.disc(0, 8, 0, 3.2, "spruce_planks");
        for (int y = 9; y <= 12; y++) {
            c.ring(0, y, 0, 3.2, 1, y == 10 ? "stripped_oak_wood" : "spruce_planks");
        }
        ctx.arch().roof(c.at(0, 13, 0), 3, Roof.CONE);
    }

    private static MapSpec lostCivilization() {
        return new MapSpec("lost_civilization", "Lost Civilization", "OVERGROWN", true)
                .layout(Layout.DIAGONAL)
                .style(Style.of("surface=moss_block", "path=mossy_cobblestone", "shore=mossy_cobblestone", "wall=tuff_bricks", "aged=mossy_stone_bricks", "trim=chiseled_tuff_bricks",
                        "pillar=polished_tuff", "plank=mangrove_planks", "floor=tuff_bricks", "roof=tuff_brick", "fence=mangrove_fence", "accent=waxed_oxidized_copper",
                        "log=dark_oak_log", "glow=verdant_froglight", "rail=tuff_brick_wall"))
                .shape(a -> 0.92 - 0.12 * Math.exp(-Math.pow((Math.abs(a) - 2.2) * 3, 2)))
                .profile((x, z, d, n) -> 5 + 2 * n + (Math.abs(n) > 0.32 ? 4 : 0))
                .centerProfile((x, z, d, n) -> 3 + 6 * Math.min(1, d * 1.5) + n)
                .bridge(new BridgeStyle(Form.HUMPS, "tuff_bricks", "tuff_brick_slab", "mossy_stone_bricks", "tuff_brick_wall", "polished_tuff", "lantern"))
                .trees(Tree.DARK_OAK, Tree.MANGROVE, Tree.FLOWERING)
                .plants(0.35, "moss_carpet", "fern", "azalea", "short_grass", "flowering_azalea", "moss_carpet")
                .caves("moss_block", "waxed_oxidized_cut_copper").crop("pumpkin")
                .slots(MapKit.slots("LANDMARK", -110, 0.5, "VILLAGE", 120, 0.52, "FARM", 60, 0.6, "MINE", -40, 0.55, "MINE2", 175, 0.6))
                .island(ctx -> {
                    Canvas c = ctx.on("LANDMARK");
                    int r = ctx.scale(9, 4);
                    // A roofless amphitheatre: concentric rings that step up away from the stage.
                    for (int i = 0; i < 3; i++) {
                        for (int x = -r; x <= r; x++) {
                            for (int z = -r; z <= r; z++) {
                                double d = Math.hypot(x, z);
                                if (d <= r - i && d > r - i - 1.05 && z > -1) {
                                    c.foundation(x, -1, z, 8, "tuff_bricks");
                                    c.fill(x, 0, z, x, 2 - i, z, "tuff_bricks");
                                }
                            }
                        }
                    }
                    for (int x = -r; x <= r; x += Math.max(2, r / 3)) {
                        ctx.arch().brokenPillar(c, x, -r / 2 - 1, 5 + Math.floorMod(x, 4));
                    }
                    if (ctx.large()) {
                        ruinedStreet(ctx, ctx.on("VILLAGE"));
                    }
                    ctx.scatter(ctx.scale(8, 3), 2, 0.85, s -> ctx.arch().brokenPillar(s, 0, 0, 3 + ctx.random().nextInt(6)));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(12, 6);
                    core.disc(0, 0, 0, r, "tuff_bricks");
                    core.ring(0, 0, 0, r, 1.2, "waxed_oxidized_copper");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y(), 0);
                        ctx.arch().arch(side.at(0, 0, -r), 3, 7, 2);
                        ctx.arch().pillar(side, r - 3, r - 3, 10);
                        ctx.arch().pillar(side, r - 5, r - 1, 6);
                    });
                    ctx.arch().statue(core, ctx.scale(3, 1));
                    MapKit.ring(ctx, ctx.scale(8, 4), 1, "rare");
                    core.set(ctx.scale(8, 4), 1, 1, "enchanting_table");
                    MapKit.field(ctx, ctx.scale(18, 8), ctx.scale(6, 3), "common");
                    MapKit.field(ctx, ctx.scale(15, 7), ctx.scale(15, 7), "uncommon");
                });
    }

    private static void ruinedStreet(IslandContext ctx, Canvas c) {
        for (int side = -1; side <= 1; side += 2) {
            for (int block = 0; block < 2; block++) {
                int z = -5 + block * 6;
                int height = 3 + block * 2;
                ctx.arch().wall(c, side * 3, z, side * 3, z + 4, height);
                ctx.arch().wall(c, side * 3, z + 4, side * 7, z + 4, height - 1);
                c.clear(side * 3, 1, z + 2, side * 3, 2, z + 2);
                c.set(side * 5, 1, z + 3, StructureGenerator.slab("tuff_bricks"));
            }
        }
    }
}
