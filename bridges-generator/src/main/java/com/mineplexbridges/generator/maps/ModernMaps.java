package com.mineplexbridges.generator.maps;

import com.mineplexbridges.generator.BridgeStyle;
import com.mineplexbridges.generator.BridgeStyle.Form;
import com.mineplexbridges.generator.IslandContext;
import com.mineplexbridges.generator.Layout;
import com.mineplexbridges.generator.MapSpec;
import com.mineplexbridges.generator.MapSpec.Hazard;
import com.mineplexbridges.generator.arch.Flora;
import com.mineplexbridges.generator.arch.Flora.Tree;
import com.mineplexbridges.generator.arch.StructureGenerator.Roof;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.Canvas;

import java.util.List;

/** Ten maps built around modern blocks. */
final class ModernMaps {

    private ModernMaps() {
    }

    static List<MapSpec> all() {
        return List.of(obsidianSanctum(), aetherSpires(), clockworkCitadel(), endRift(), trialVaults(),
                paleGardenKeep(), cherryShrines(), sculkAbyss(), coralArchipelago(), amberCanyon());
    }

    private static MapSpec obsidianSanctum() {
        return new MapSpec("obsidian_sanctum", "Obsidian Sanctum", "VOLCANIC", false)
                .hazard(Hazard.VOID)
                .layout(Layout.CROSS)
                .style(Style.of("surface=blackstone", "soil=blackstone", "rock=blackstone", "path=polished_basalt", "wall=polished_blackstone_bricks",
                        "aged=cracked_polished_blackstone_bricks", "trim=polished_blackstone", "pillar=polished_basalt", "plank=crimson_planks", "floor=polished_blackstone",
                        "roof=polished_blackstone_brick", "fence=crimson_fence", "glass=red_stained_glass_pane", "lamp=lantern", "glow=shroomlight", "accent=crying_obsidian",
                        "log=crimson_stem", "rail=polished_blackstone_wall"))
                .shape(a -> 0.88 + 0.08 * Math.abs(Math.sin(3 * a)))
                .profile((x, z, d, n) -> 4 + 2 * n + 20 * Math.exp(-Math.pow((Math.hypot(x + 0.1, z - 0.66) - 0.2) / 0.09, 2)))
                .centerProfile((x, z, d, n) -> 5 + 7 * Math.exp(-Math.pow((d - 0.66) / 0.08, 2)) * (n > 0 ? 1 : 0))
                .bridge(new BridgeStyle(Form.ARCH, "polished_blackstone_bricks", "polished_blackstone_brick_slab", "obsidian", "polished_blackstone_wall", "blackstone", "shroomlight"))
                .trees(Tree.CRIMSON, Tree.DEAD)
                .plants(0.1, "crimson_roots", "crimson_fungus", "crimson_roots")
                .caves("magma_block", "gilded_blackstone").crop("potatoes[age=7]")
                .animals("COW", "COW", "PIG", "PIG", "CHICKEN")
                .slots(MapKit.slots("LANDMARK", -70, 0.5, "VILLAGE", 72, 0.5, "FARM", 130, 0.42, "MINE", -128, 0.42, "MINE2", 25, 0.5, "SPAWN", 180, 0.05))
                .island(ctx -> {
                    MapKit.stronghold(ctx, ctx.on("LANDMARK"), Roof.SPIKE);
                    if (ctx.large()) {
                        ctx.arch().roundTower(ctx.on("VILLAGE"), 5, 22, Roof.SPIKE);
                        crater(ctx);
                    }
                    ctx.scatter(ctx.scale(12, 4), 2, 0.9, c -> ctx.arch().spike(c, 5 + ctx.random().nextInt(8), 2, "basalt", "obsidian"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(13, 6);
                    ctx.arch().platform(core, r, r, 2);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().turret(side.at(r - 2, 0, r - 2), 2, ctx.scale(17, 8), Roof.SPIKE);
                        ctx.arch().wall(side, 4, r - 1, r - 4, r - 1, 5);
                        ctx.arch().wall(side, -4, r - 1, -r + 4, r - 1, 3);
                        // Lava sits behind glass, one block below the floor: decoration, never a hazard.
                        side.fill(4, -2, 4, r - 5, -2, 6, "lava");
                        side.fill(4, -1, 4, r - 5, -1, 6, "red_stained_glass");
                    });
                    core.fill(-2, 2, -2, 2, 2, 2, "obsidian");
                    core.set(0, 3, 0, "enchanting_table");
                    MapKit.corners(ctx, 2, 3, "rare");
                    MapKit.ring(ctx, r - 4, 2, "uncommon");
                    MapKit.field(ctx, ctx.scale(20, 10), ctx.scale(5, 3), "common");
                });
    }

    private static void crater(IslandContext ctx) {
        int r = ctx.radius();
        double fx = -ctx.slot("GATE0").x() / (0.86 * r);
        double fz = -ctx.slot("GATE0").z() / (0.86 * r);
        int cx = (int) Math.round(fx * 0.66 * r + fz * 0.1 * r);
        int cz = (int) Math.round(fz * 0.66 * r - fx * 0.1 * r);
        Canvas c = ctx.onGround(cx, cz);
        c.disc(0, 0, 0, 4, "magma_block");
        c.disc(0, 0, 0, 3, "lava");
        c.disc(0, -1, 0, 5, "obsidian");
        c.ring(0, 0, 0, 5.2, 1.2, "obsidian");
        ctx.field().reserve(cx, cz, 7);
    }

    private static MapSpec aetherSpires() {
        return new MapSpec("aether_spires", "Aether Spires", "CELESTIAL", false)
                .hazard(Hazard.VOID)
                .layout(Layout.PINWHEEL)
                .style(Style.of("path=smooth_quartz", "wall=quartz_bricks", "aged=calcite", "trim=smooth_quartz", "pillar=quartz_pillar", "plank=birch_planks",
                        "floor=smooth_quartz", "roof=smooth_quartz", "fence=birch_fence", "glass=light_blue_stained_glass_pane", "glow=sea_lantern", "accent=gold_block",
                        "log=birch_log", "rail=diorite_wall"))
                .shape(a -> 0.82 + 0.14 * Math.cos(2 * a))
                .profile((x, z, d, n) -> 5 + 3 * n + 4 * Math.cos(d * 6))
                .centerProfile((x, z, d, n) -> 6 + n)
                .bridge(new BridgeStyle(Form.ARCH, "light_blue_stained_glass", "smooth_quartz_slab", "quartz_block", "end_rod", "white_stained_glass", ""))
                .trees(Tree.BIRCH, Tree.GOLDEN, Tree.FLOWERING)
                .plants(0.2, "short_grass", "white_tulip", "azure_bluet", "lily_of_the_valley", "oxeye_daisy")
                .caves("amethyst_block", "calcite")
                .animals("SHEEP", "SHEEP", "CHICKEN", "COW", "RABBIT")
                .slots(MapKit.slots("LANDMARK", 175, 0.56, "VILLAGE", -95, 0.5, "FARM", 100, 0.5, "MINE", -40, 0.6, "MINE2", 140, 0.3))
                .island(ctx -> {
                    ctx.arch().roundTower(ctx.on("LANDMARK"), ctx.scale(6, 3), ctx.scale(24, 12), Roof.CONE);
                    if (ctx.large()) {
                        Canvas c = ctx.on("VILLAGE");
                        ctx.arch().roundPlatform(c, 7, 1);
                        for (int i = 0; i < 6; i++) {
                            double a = i * Math.PI / 3;
                            ctx.arch().pillar(c, (int) Math.round(Math.cos(a) * 5), (int) Math.round(Math.sin(a) * 5), 6);
                        }
                        ctx.arch().dome(c.at(0, 7, 0), 6, "white_stained_glass", "gold_block");
                    }
                    clouds(ctx, ctx.scale(6, 2));
                    ctx.scatter(ctx.scale(6, 2), 2, 0.85, c -> ctx.arch().crystal(c, 5 + ctx.random().nextInt(5), 2, 0.2, 0.1, "amethyst_block", "light_blue_stained_glass"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(13, 6);
                    ctx.arch().roundPlatform(core, r, 2);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4 + Math.PI / 8;
                        ctx.arch().pillar(core.at(0, 1, 0), (int) Math.round(Math.cos(a) * (r - 2)), (int) Math.round(Math.sin(a) * (r - 2)), ctx.scale(11, 6));
                    }
                    ctx.arch().dome(core.at(0, ctx.scale(11, 6) + 2, 0), r - 1, "white_stained_glass", "smooth_quartz");
                    ctx.arch().roof(core.at(0, ctx.scale(11, 6) + r + 2, 0), 2, Roof.CONE);
                    core.set(0, 2, 0, "enchanting_table");
                    MapKit.ring(ctx, 4, 2, "rare");
                    MapKit.corners(ctx, ctx.scale(6, 3), 2, "uncommon");
                    MapKit.field(ctx, ctx.scale(20, 10), 0, "common");
                });
    }

    /** Decorative clouds around the island, out of walking reach. */
    private static void clouds(IslandContext ctx, int count) {
        int r = ctx.radius();
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count + 0.4;
            int y = 46 + ctx.random().nextInt(8);
            Canvas c = ctx.canvas().at((int) Math.round(Math.cos(a) * r * 0.98), y, (int) Math.round(Math.sin(a) * r * 0.98));
            c.ellipsoid(0, 0, 0, 5, 1.6, 3.4, "white_wool");
            c.ellipsoid(3, 1, 1, 3, 1.6, 2.6, "white_stained_glass");
        }
    }

    private static MapSpec clockworkCitadel() {
        return new MapSpec("clockwork_citadel", "Clockwork Citadel", "STEAMPUNK", false)
                .hazard(Hazard.VOID)
                .layout(Layout.TWIN)
                .style(Style.of("surface=polished_andesite", "soil=andesite", "path=waxed_cut_copper", "wall=bricks", "aged=granite", "trim=waxed_cut_copper",
                        "pillar=stripped_dark_oak_log", "plank=dark_oak_planks", "floor=waxed_exposed_cut_copper", "roof=waxed_weathered_cut_copper", "fence=dark_oak_fence",
                        "glass=orange_stained_glass_pane", "glow=redstone_lamp[lit=true]", "accent=waxed_copper_block", "log=dark_oak_log", "rail=iron_bars"))
                .shape(a -> Math.min(0.96, 0.82 / Math.max(Math.abs(Math.cos(a)), Math.abs(Math.sin(a)))))
                .profile((x, z, d, n) -> 4 + (z > 0.25 ? 4 : 0) + (x > 0.35 ? 3 : 0))
                .centerProfile((x, z, d, n) -> 5)
                .bridge(new BridgeStyle(Form.FLAT, "waxed_copper_grate", "waxed_cut_copper_slab", "waxed_cut_copper", "iron_bars", "iron_chain", "redstone_lamp[lit=true]"))
                .trees(Tree.DARK_OAK, Tree.OAK)
                .plants(0)
                .caves("waxed_copper_block", "waxed_oxidized_copper")
                .slots(MapKit.slots("LANDMARK", 180, 0.55, "VILLAGE", 110, 0.55, "FARM", -110, 0.55, "MINE", 65, 0.58, "MINE2", -62, 0.58, "SPAWN", 0, 0.1))
                .island(ctx -> {
                    ctx.arch().clockTower(ctx.on("LANDMARK"), ctx.scale(5, 3), ctx.scale(24, 12));
                    Canvas gears = ctx.on("LANDMARK").at(ctx.scale(8, 4), ctx.scale(5, 3), 0);
                    ctx.arch().gear(gears.rotate(1), ctx.scale(4, 2), "waxed_cut_copper", "gold_block");
                    if (ctx.large()) {
                        ctx.arch().house(ctx.on("VILLAGE").at(0, 0, -4), 5, 9, 5);
                        for (int side = -1; side <= 1; side += 2) {
                            Canvas stack = ctx.on("VILLAGE").at(side * 6, 0, 2);
                            stack.foundation(0, 0, 0, 8, "bricks");
                            stack.fill(0, 1, 0, 0, 12, 0, "bricks");
                            stack.set(0, 13, 0, "campfire");
                        }
                    }
                    gardens(ctx);
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(12, 6);
                    ctx.arch().roundPlatform(core, r, 2);
                    int height = ctx.scale(16, 9);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().turret(side.at(r - 3, 0, r - 3), 2, height, Roof.CONE);
                        ctx.arch().gear(side.at(0, height - 2, -r + 2), ctx.scale(6, 3), "waxed_cut_copper", "gold_block");
                        for (int i = 2; i < r - 2; i += 3) {
                            ctx.arch().chain(side, i, height - 1, i, 4, "iron_chain");
                        }
                        side.line(0, height, 0, r - 3, height, r - 3, "waxed_cut_copper");
                    });
                    core.set(0, 2, 0, "enchanting_table");
                    MapKit.ring(ctx, 5, 2, "rare");
                    MapKit.field(ctx, ctx.scale(19, 10), ctx.scale(8, 4), "common");
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(17, 8), "uncommon");
                });
    }

    /** Raised planters, so trees have soil on an otherwise paved island. */
    private static void gardens(IslandContext ctx) {
        ctx.scatter(ctx.scale(5, 2), 4, 0.8, c -> {
            c.disc(0, 0, 0, 3.4, "waxed_cut_copper");
            c.disc(0, 0, 0, 2.4, "grass_block");
            c.set(1, 1, 1, "fern");
            c.set(-1, 1, 2, "short_grass");
            Flora.tree(c.at(0, 1, 0), Tree.OAK, ctx.random());
        });
    }

    private static MapSpec endRift() {
        return new MapSpec("end_rift", "End Rift", "END", false)
                .hazard(Hazard.VOID)
                .layout(Layout.STEPPING)
                .style(Style.of("surface=end_stone", "soil=end_stone", "rock=end_stone", "path=end_stone_bricks", "wall=purpur_block", "aged=end_stone_bricks", "trim=purpur_pillar",
                        "pillar=purpur_pillar", "plank=warped_planks", "floor=end_stone_bricks", "roof=purpur", "fence=warped_fence", "glass=magenta_stained_glass_pane",
                        "lamp=end_rod", "glow=pearlescent_froglight", "accent=obsidian", "log=warped_stem", "rail=end_stone_brick_wall"))
                .shape(a -> 0.8 + 0.15 * Math.abs(Math.cos(1.5 * a)))
                .profile((x, z, d, n) -> 5 + 4 * n)
                .centerProfile((x, z, d, n) -> 5 + 3 * n)
                .bridge(new BridgeStyle(Form.HUMPS, "purpur_block", "purpur_slab", "end_stone_bricks", "end_stone_brick_wall", "obsidian", "end_rod"))
                .trees(Tree.WARPED, Tree.WARPED, Tree.CHORUS)
                .plants(0.06, "warped_roots", "nether_sprouts")
                .caves("purple_stained_glass", "amethyst_block").crop("beetroots[age=3]")
                .animals("COW", "SHEEP", "PIG", "CHICKEN")
                .slots(MapKit.slots("LANDMARK", 100, 0.52, "VILLAGE", -140, 0.55, "FARM", -70, 0.55, "MINE", 165, 0.55, "MINE2", -20, 0.4))
                .island(ctx -> {
                    ctx.arch().squareTower(ctx.on("LANDMARK"), ctx.scale(5, 3), ctx.scale(21, 11), Roof.PYRAMID);
                    if (ctx.large()) {
                        portal(ctx.on("VILLAGE"), 4, 9);
                    }
                    ctx.scatter(ctx.scale(8, 2), 2, 0.85, c -> Flora.tree(c.at(0, 1, 0), Tree.CHORUS, ctx.random()));
                    ctx.scatter(ctx.scale(7, 2), 2, 0.85, c -> ctx.arch().crystal(c, 5 + ctx.random().nextInt(6), 2, 0.3, -0.2, "purple_stained_glass", "amethyst_block"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(13, 6);
                    ctx.arch().roundPlatform(core, r, 2);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().spike(side.at(r - 3, 0, r - 3), ctx.scale(16, 8), 3, "obsidian", "crying_obsidian");
                        side.set(r - 3, ctx.scale(16, 8) + 1, r - 3, "end_rod");
                    });
                    // The rift: a floating torn ring above the altar.
                    Canvas rift = core.at(0, ctx.scale(12, 8), 0);
                    for (int i = 0; i < 90; i++) {
                        double a = i * Math.PI / 45;
                        double rr = ctx.scale(8, 4) + Math.sin(a * 4);
                        if (i % 23 < 19) {
                            rift.set((int) Math.round(Math.cos(a) * rr), (int) Math.round(Math.sin(a * 2) * 2), (int) Math.round(Math.sin(a) * rr),
                                    i % 3 == 0 ? "crying_obsidian" : "purple_stained_glass");
                        }
                    }
                    core.set(0, 2, 0, "enchanting_table");
                    MapKit.ring(ctx, 4, 2, "rare");
                    MapKit.field(ctx, ctx.scale(20, 9), ctx.scale(4, 2), "common");
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(17, 8), "uncommon");
                });
    }

    private static void portal(Canvas c, int half, int height) {
        c.foundation(-half, 0, -1, half, 1, 8, "obsidian");
        for (int y = 0; y <= height; y++) {
            for (int x = -half; x <= half; x++) {
                boolean frame = Math.abs(x) == half || y == 0 || y == height;
                if (frame) {
                    c.set(x, y, 0, (x + y) % 4 == 0 ? "crying_obsidian" : "obsidian");
                } else if (y > 3) {
                    c.set(x, y, 0, "purple_stained_glass");
                }
            }
        }
    }

    private static MapSpec trialVaults() {
        return new MapSpec("trial_vaults", "Trial Vaults", "TRIAL", false)
                .hazard(Hazard.VOID)
                .layout(Layout.CROSS)
                .style(Style.of("path=polished_tuff", "wall=tuff_bricks", "aged=tuff", "trim=chiseled_tuff_bricks", "pillar=waxed_oxidized_chiseled_copper", "plank=spruce_planks",
                        "floor=polished_tuff", "roof=waxed_oxidized_cut_copper", "fence=spruce_fence", "glass=waxed_copper_grate", "glow=waxed_oxidized_copper_bulb[lit=true]",
                        "accent=waxed_copper_bulb[lit=true]", "log=spruce_log", "rail=tuff_brick_wall"))
                .shape(a -> Math.min(0.95, 0.86 / Math.max(Math.abs(Math.cos(a + 0.785)), Math.abs(Math.sin(a + 0.785)))))
                .profile((x, z, d, n) -> 5 + 3 * n - (Math.abs(x) < 0.16 && z > -0.2 ? 2 : 0))
                .centerProfile((x, z, d, n) -> 4)
                .bridge(new BridgeStyle(Form.FLAT, "waxed_oxidized_cut_copper", "waxed_oxidized_cut_copper_slab", "tuff_bricks", "tuff_brick_wall", "waxed_oxidized_copper",
                        "waxed_copper_bulb[lit=true]"))
                .trees(Tree.SPRUCE, Tree.OAK)
                .plants(0.15, "short_grass", "fern", "bush")
                .caves("waxed_oxidized_copper", "waxed_weathered_cut_copper")
                .slots(MapKit.slots("LANDMARK", -125, 0.52, "VILLAGE", 70, 0.52, "FARM", 125, 0.56, "MINE", -60, 0.6, "MINE2", 170, 0.55))
                .island(ctx -> {
                    MapKit.stronghold(ctx, ctx.on("LANDMARK"), Roof.FLAT);
                    if (ctx.large()) {
                        vaultHall(ctx, ctx.on("VILLAGE"));
                    }
                    ctx.arch().arch(ctx.outward("GATE0").at(0, 0, 1), 3, 6, 3);
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(12, 6);
                    if (half >= 10) {
                        ctx.arch().keep(core, half, 12, Roof.DOME, true);
                        ctx.fourfold(c -> {
                            Canvas side = c.at(0, ctx.slot("CORE").y() + 1, 0);
                            side.set(half - 4, 0, -half + 2, "vault[facing=south]");
                            side.set(half - 6, 0, -half + 2, "waxed_oxidized_copper_bulb[lit=true]");
                        });
                        MapKit.corners(ctx, 4, 1, "rare");
                        ctx.chest(core, 0, 7, 0, "epic");
                    } else {
                        ctx.arch().temple(core, half, half, 5);
                        MapKit.corners(ctx, half - 2, 2, "rare");
                    }
                    core.set(0, half >= 10 ? 1 : 2, 0, "enchanting_table");
                    MapKit.field(ctx, ctx.scale(20, 9), ctx.scale(9, 4), "common");
                });
    }

    private static void vaultHall(IslandContext ctx, Canvas c) {
        c.foundation(-6, -1, -5, 6, 5, 10, "tuff_bricks");
        c.fill(-6, 0, -5, 6, 0, 5, "polished_tuff");
        for (int i = 0; i < 4; i++) {
            int z = -5 + i * 3;
            for (int side = -1; side <= 1; side += 2) {
                c.fill(side * 6, 1, z, side * 6, 5, z, "tuff_bricks");
                c.set(side * 5, 5, z, "tuff_bricks");
                c.set(side * 4, 6, z, "waxed_oxidized_cut_copper");
            }
            c.fill(-3, 6, z, 3, 6, z, "waxed_oxidized_cut_copper");
            c.set(0, 5, z, "lantern[hanging=true]");
        }
        c.set(0, 1, 3, "vault[facing=north]");
        c.set(-2, 1, 3, "decorated_pot");
        c.set(2, 1, 3, "decorated_pot");
    }

    private static MapSpec paleGardenKeep() {
        return new MapSpec("pale_garden_keep", "Pale Garden Keep", "PALE_GARDEN", false)
                .layout(Layout.DIAGONAL)
                .style(Style.of("path=pale_moss_block", "shore=pale_moss_block", "wall=stone_bricks", "aged=cracked_stone_bricks", "trim=resin_bricks", "pillar=stripped_pale_oak_log",
                        "plank=pale_oak_planks", "floor=pale_oak_planks", "roof=deepslate_tile", "fence=pale_oak_fence", "glass=gray_stained_glass_pane", "glow=ochre_froglight",
                        "accent=chiseled_resin_bricks", "log=pale_oak_log", "rail=resin_brick_wall"))
                .shape(a -> 0.9 + 0.07 * Math.sin(3 * a + 1))
                .profile((x, z, d, n) -> 5 + 3 * n + 4 * Math.max(0, -x))
                .centerProfile((x, z, d, n) -> 5 + n)
                .bridge(new BridgeStyle(Form.ARCH, "pale_oak_planks", "pale_oak_slab", "resin_bricks", "resin_brick_wall", "stone_bricks", "lantern"))
                .trees(Tree.PALE_OAK)
                .plants(0.4, "pale_moss_carpet", "closed_eyeblossom", "pale_moss_carpet", "open_eyeblossom", "short_grass")
                .caves("pale_moss_block", "resin_block")
                .slots(MapKit.slots("LANDMARK", -90, 0.52, "VILLAGE", 165, 0.58, "FARM", 80, 0.56, "MINE", 125, 0.56, "MINE2", -35, 0.62))
                .island(ctx -> {
                    ctx.arch().roundTower(ctx.on("LANDMARK"), ctx.scale(6, 3), ctx.scale(21, 11), Roof.CONE);
                    if (ctx.large()) {
                        chapel(ctx, ctx.on("VILLAGE").at(0, 0, -5), 4, 11, 9);
                    }
                    ctx.scatter(ctx.scale(7, 2), 1, 0.8, c -> {
                        c.set(0, 1, 0, "stone_brick_wall");
                        c.set(0, 2, 0, "resin_bricks");
                        c.set(0, 0, 1, "podzol");
                        c.set(0, 0, 2, "podzol");
                    });
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int arm = ctx.scale(13, 7);
                    // A cruciform abandoned cathedral: every arm is identical and open at its end.
                    core.foundation(-arm, -1, -arm, arm, arm, 8, "stone_bricks");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y(), 0);
                        nave(ctx, side, 4, 4, arm, ctx.scale(11, 7));
                    });
                    core.fill(-4, 0, -4, 4, 0, 4, "pale_oak_planks");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y(), 0);
                        side.fill(4, 1, 4, 4, ctx.scale(17, 10), 4, "stone_bricks");
                    });
                    core.walls(-4, ctx.scale(12, 8), -4, 4, ctx.scale(17, 10), 4, "stone_bricks");
                    ctx.arch().roof(core.at(0, ctx.scale(17, 10) + 1, 0), 4, Roof.PYRAMID);
                    core.set(0, 1, 0, "enchanting_table");
                    MapKit.corners(ctx, 3, 1, "rare");
                    MapKit.field(ctx, ctx.scale(15, 9), ctx.scale(15, 9), "uncommon");
                    MapKit.field(ctx, ctx.scale(9, 6), ctx.scale(20, 11), "common");
                });
    }

    private static void nave(IslandContext ctx, Canvas c, int half, int from, int to, int height) {
        for (int z = from; z <= to; z++) {
            c.fill(-half + 1, 0, -z, half - 1, 0, -z, "pale_oak_planks");
            for (int side = -1; side <= 1; side += 2) {
                for (int y = 0; y <= height - 4; y++) {
                    boolean window = z % 4 >= 1 && z % 4 <= 2 && y >= 3 && y <= height - 5;
                    c.set(side * half, y, -z, window ? "orange_stained_glass_pane" : ctx.arch().masonry(c, side * half, y, -z, height));
                }
            }
            for (int i = 0; i < half; i++) {
                c.set(-half + i, height - 4 + i + 1, -z, "deepslate_tile_stairs[facing=east]");
                c.set(half - i, height - 4 + i + 1, -z, "deepslate_tile_stairs[facing=west]");
            }
            c.set(0, height + 1, -z, "deepslate_tiles");
            if (z % 4 == 0) {
                c.set(0, height, -z, "lantern[hanging=true]");
                c.set(half + 1, 0, -z, "stone_bricks");
                c.set(half + 1, 1, -z, "stone_brick_wall");
                c.set(-half - 1, 0, -z, "stone_bricks");
                c.set(-half - 1, 1, -z, "stone_brick_wall");
            }
        }
    }

    private static void chapel(IslandContext ctx, Canvas c, int half, int depth, int height) {
        c.foundation(-half, -1, 0, half, depth, 10, "stone_bricks");
        nave(ctx, c.rotate(2), half, 0, depth, height);
        c.fill(-half + 1, 1, depth, half - 1, height - 3, depth, "stone_bricks");
        c.fill(-1, 3, depth, 1, 5, depth, "orange_stained_glass_pane");
        c.set(-2, 1, depth - 1, "crafting_table");
        c.set(2, 1, depth - 1, "furnace[facing=north]");
    }

    private static MapSpec cherryShrines() {
        return new MapSpec("cherry_shrines", "Cherry Shrines", "CHERRY", false)
                .layout(Layout.CROSS)
                .style(Style.of("path=polished_andesite", "shore=sand", "wall=smooth_stone", "aged=andesite", "trim=polished_andesite", "pillar=stripped_mangrove_log",
                        "plank=cherry_planks", "floor=cherry_planks", "roof=dark_prismarine", "fence=cherry_fence", "glass=white_stained_glass_pane", "accent=gold_block",
                        "log=cherry_log", "glow=ochre_froglight", "rail=mangrove_fence"))
                .shape(a -> 0.86 + 0.1 * Math.cos(a * 2 + 1.2))
                .profile((x, z, d, n) -> Math.round((4 + 14 * Math.max(0, z)) / 2.0) * 2 + 1.5 * n)
                .centerProfile((x, z, d, n) -> 12 - 8 * d + n)
                .bridge(new BridgeStyle(Form.ARCH, "mangrove_planks", "mangrove_slab", "stripped_mangrove_wood", "mangrove_fence", "mangrove_planks", "lantern"))
                .trees(Tree.CHERRY)
                .plants(0.3, "pink_petals[flower_amount=4]", "short_grass", "pink_tulip", "pink_petals[flower_amount=2]", "fern")
                .caves("calcite", "cherry_wood")
                .slots(MapKit.slots("LANDMARK", 180, 0.55, "VILLAGE", -100, 0.55, "FARM", 60, 0.56, "MINE", 115, 0.6, "MINE2", -145, 0.72, "SPAWN", 0, 0.14))
                .island(ctx -> {
                    ctx.arch().pagoda(ctx.on("LANDMARK"), ctx.scale(6, 3), ctx.scale(4, 2));
                    ctx.arch().torii(ctx.outward("GATE0").at(0, 0, 1), 4, 6, "stripped_mangrove_log", "stripped_mangrove_wood");
                    if (ctx.large()) {
                        pond(ctx.on("VILLAGE"), 6);
                    }
                    ctx.scatter(ctx.scale(6, 2), 1, 0.8, c -> {
                        c.set(0, 1, 0, "andesite_wall");
                        c.set(0, 2, 0, "polished_andesite");
                        c.set(0, 3, 0, "lantern");
                    });
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(10, 5);
                    ctx.arch().platform(core, half + 3, half + 3, 2);
                    Canvas top = core.at(0, 2, 0);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        side.fill(half - 2, 0, half - 2, half - 2, 5, half - 2, "stripped_mangrove_log");
                        side.fill(3, 0, half - 2, 3, 5, half - 2, "stripped_mangrove_log");
                        side.fill(-3, 0, half - 2, -3, 5, half - 2, "stripped_mangrove_log");
                        ctx.arch().torii(side.at(0, -2, half + 7), 4, 7, "stripped_mangrove_log", "stripped_mangrove_wood");
                    });
                    top.fill(-half + 2, 6, -half + 2, half - 2, 6, half - 2, "cherry_planks");
                    ctx.arch().roof(top.at(0, 6, 0), half, Roof.PYRAMID);
                    top.set(0, 5, 0, "lantern[hanging=true]");
                    core.set(0, 2, 0, "enchanting_table");
                    MapKit.corners(ctx, 2, 2, "rare");
                    MapKit.field(ctx, ctx.scale(18, 9), ctx.scale(12, 5), "common");
                    MapKit.field(ctx, ctx.scale(12, 5), ctx.scale(19, 9), "uncommon");
                });
    }

    private static void pond(Canvas c, int radius) {
        c.disc(0, -2, 0, radius, "clay");
        c.disc(0, -1, 0, radius, "clay");
        c.disc(0, 0, 0, radius, "polished_andesite");
        c.disc(0, 0, 0, radius - 1.2, "water");
        c.set(2, 1, 1, "lily_pad");
        c.set(-2, 1, -2, "lily_pad");
        c.fill(-1, 1, -radius + 1, 1, 1, radius - 1, "mangrove_slab");
    }

    private static MapSpec sculkAbyss() {
        return new MapSpec("sculk_abyss", "Sculk Abyss", "DEEP_DARK", false)
                .hazard(Hazard.VOID)
                .layout(Layout.PINWHEEL)
                .style(Style.of("surface=deepslate", "soil=deepslate", "rock=deepslate", "path=deepslate_tiles", "wall=deepslate_bricks", "aged=cracked_deepslate_bricks",
                        "trim=polished_deepslate", "pillar=chiseled_deepslate", "plank=dark_oak_planks", "floor=deepslate_tiles", "roof=deepslate_tile", "fence=dark_oak_fence",
                        "glass=cyan_stained_glass_pane", "lamp=soul_lantern", "glow=sea_lantern", "accent=sculk", "log=dark_oak_log", "rail=deepslate_brick_wall"))
                .shape(a -> 0.8 + 0.12 * Math.sin(4 * a + 0.5) * Math.cos(a))
                .profile((x, z, d, n) -> 5 + 5 * n + (n > 0.3 ? 7 : 0))
                .centerProfile((x, z, d, n) -> 5 + 2 * n)
                .bridge(new BridgeStyle(Form.SAG, "deepslate_tiles", "deepslate_tile_slab", "deepslate_bricks", "deepslate_brick_wall", "deepslate_bricks", "soul_lantern"))
                .trees(Tree.DARK_OAK, Tree.DEAD)
                .plants(0.05, "warped_roots", "fern")
                .caves("sculk", "sea_lantern").crop("potatoes[age=7]")
                .slots(MapKit.slots("LANDMARK", 140, 0.54, "VILLAGE", -75, 0.52, "FARM", 85, 0.58, "MINE", -130, 0.55, "MINE2", -20, 0.45))
                .island(ctx -> {
                    Canvas c = ctx.on("LANDMARK");
                    ribcage(c, ctx.scale(8, 4), ctx.scale(9, 6));
                    if (ctx.large()) {
                        ctx.arch().squareTower(ctx.on("VILLAGE"), 4, 17, Roof.BATTLEMENT);
                    }
                    ctx.scatter(ctx.scale(10, 3), 2, 0.88, s -> {
                        ctx.arch().spike(s, 6 + ctx.random().nextInt(8), 2, "deepslate", "sculk");
                    });
                    ctx.scatter(ctx.scale(10, 3), 1, 0.8, s -> {
                        s.disc(0, 0, 0, 1.6, "sculk");
                        s.set(0, 1, 0, "soul_lantern");
                    });
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(13, 6);
                    core.disc(0, 0, 0, r, "deepslate_tiles");
                    core.ring(0, 0, 0, r - 2, 1.2, "sculk");
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y(), 0);
                        ctx.arch().arch(side.at(0, 0, -r), 3, 8, 3);
                        ctx.arch().turret(side.at(r - 4, 0, r - 4), 2, ctx.scale(14, 7), Roof.SPIKE);
                    });
                    // An inert gate of reinforced deepslate looms over the altar.
                    portalFrame(core.at(0, ctx.scale(8, 6), 0), ctx.scale(6, 3), ctx.scale(8, 5));
                    core.set(0, 1, 0, "enchanting_table");
                    MapKit.ring(ctx, 4, 1, "rare");
                    MapKit.field(ctx, ctx.scale(20, 10), 0, "common");
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(17, 8), "uncommon");
                });
    }

    private static void ribcage(Canvas c, int half, int height) {
        for (int z = -half; z <= half; z += 3) {
            for (int side = -1; side <= 1; side += 2) {
                for (int y = 0; y <= height; y++) {
                    double t = y / (double) height;
                    int x = side * (int) Math.round(half * 0.7 * Math.sqrt(Math.max(0, 1 - Math.pow(t * 1.05 - 0.1, 2))));
                    c.set(x, y, z, "bone_block");
                    c.foundation(x, 0, z, y == 0 ? 6 : 0, "bone_block");
                }
            }
        }
        c.fill(0, height, -half, 0, height, half, "bone_block[axis=z]");
        c.set(0, 1, 0, "soul_lantern");
    }

    private static void portalFrame(Canvas c, int half, int height) {
        for (int y = 0; y <= height; y++) {
            for (int x = -half; x <= half; x++) {
                if (Math.abs(x) == half || y == 0 || y == height) {
                    c.set(x, y, 0, "polished_deepslate");
                    c.set(0, y, x, "polished_deepslate");
                }
            }
        }
        for (int x = -half + 1; x < half; x += 2) {
            c.set(x, height - 1, 0, "soul_lantern[hanging=true]");
        }
    }

    private static MapSpec coralArchipelago() {
        return new MapSpec("coral_archipelago", "Coral Archipelago", "CORAL", false)
                .layout(Layout.RING)
                .style(Style.of("path=smooth_sandstone", "shore=sand", "wall=prismarine_bricks", "aged=prismarine", "trim=smooth_quartz", "pillar=quartz_pillar", "plank=bamboo_planks",
                        "floor=smooth_sandstone", "roof=prismarine_brick", "fence=bamboo_fence", "glass=cyan_stained_glass_pane", "glow=sea_lantern", "accent=sea_lantern",
                        "log=jungle_log", "rail=prismarine_wall"))
                .shape(a -> 0.78 + 0.17 * Math.pow(Math.cos(a), 2))
                .profile((x, z, d, n) -> 3 + 2 * n + 7 * Math.exp(-(x * x + Math.pow(z - 0.5, 2)) / 0.05))
                .centerProfile((x, z, d, n) -> 4 + n)
                .bridge(new BridgeStyle(Form.ARCH, "smooth_sandstone", "smooth_sandstone_slab", "prismarine_bricks", "prismarine_wall", "prismarine", "sea_lantern"))
                .trees(Tree.PALM, Tree.PALM, Tree.MANGROVE)
                .plants(0.15, "short_grass", "fern", "pink_tulip", "orange_tulip")
                .caves("prismarine", "sea_lantern").crop("melon")
                .animals("COW", "PIG", "PIG", "CHICKEN", "TURTLE")
                .slots(MapKit.slots("LANDMARK", 180, 0.56, "VILLAGE", 105, 0.5, "FARM", -105, 0.5, "MINE", 140, 0.3, "MINE2", -28, 0.5))
                .island(ctx -> {
                    shell(ctx, ctx.on("LANDMARK"), ctx.scale(9, 4));
                    if (ctx.large()) {
                        ctx.arch().house(ctx.on("VILLAGE").at(0, 0, -3), 4, 7, 4);
                    }
                    reef(ctx, ctx.scale(22, 8));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int r = ctx.scale(13, 6);
                    ctx.arch().roundPlatform(core, r, 2);
                    ctx.fourfold(c -> {
                        Canvas side = c.at(0, ctx.slot("CORE").y() + 2, 0);
                        ctx.arch().turret(side.at(r - 4, 0, r - 4), 2, ctx.scale(12, 7), Roof.DOME);
                        ctx.arch().arch(side.at(0, 0, -r + 2), 2, 5, 2);
                    });
                    ctx.arch().dome(core.at(0, ctx.scale(9, 6), 0), ctx.scale(8, 4), "prismarine_bricks", "sea_lantern");
                    for (int i = 0; i < 4; i++) {
                        ctx.arch().pillar(core.rotate(i).at(0, 1, 0), ctx.scale(6, 3), ctx.scale(6, 3), ctx.scale(9, 6));
                    }
                    core.set(0, 2, 0, "enchanting_table");
                    MapKit.ring(ctx, 4, 2, "rare");
                    MapKit.field(ctx, ctx.scale(20, 10), ctx.scale(4, 2), "common");
                    MapKit.field(ctx, ctx.scale(17, 8), ctx.scale(17, 8), "uncommon");
                });
    }

    /** A fan-shaped amphitheatre shell with coral ribs. */
    private static void shell(IslandContext ctx, Canvas c, int radius) {
        c.foundation(-radius, -1, -2, radius, 3, 8, "smooth_sandstone");
        c.fill(-radius, 0, -2, radius, 0, 3, "smooth_sandstone");
        for (int i = 0; i <= 40; i++) {
            double a = Math.PI * i / 40;
            for (double r = 1; r <= radius; r += 0.5) {
                int x = (int) Math.round(Math.cos(a) * r);
                int y = (int) Math.round(Math.sin(a) * r);
                int z = 3 - (int) Math.round(Math.pow(y / (double) radius, 2) * 4);
                c.set(x, y + 1, z, i % 8 == 0 ? "pink_glazed_terracotta" : (int) r % 4 == 0 ? "pink_concrete" : "white_concrete");
            }
        }
        c.set(0, 1, 0, "sea_lantern");
    }

    /** Coral only survives in water, so the reef sits below sea level and is waterlogged. */
    private static void reef(IslandContext ctx, int count) {
        String[] kinds = {"tube", "brain", "bubble", "fire", "horn"};
        int r = ctx.radius();
        for (int i = 0; i < count; i++) {
            double a = ctx.random().nextDouble() * Math.PI * 2;
            int x = (int) Math.round(Math.cos(a) * (r + 2));
            int z = (int) Math.round(Math.sin(a) * (r + 2));
            if (ctx.field().isLand(x, z)) {
                continue;
            }
            Canvas c = ctx.canvas().at(x, 56, z);
            String kind = kinds[ctx.random().nextInt(kinds.length)];
            c.foundation(0, 0, 0, 6, "sand");
            int height = 2 + ctx.random().nextInt(3);
            c.fill(0, 1, 0, 0, height, 0, kind + "_coral_block");
            c.set(1, height - 1, 0, kind + "_coral_block");
            c.set(0, height, 1, kind + "_coral_block");
            c.set(0, height + 1, 0, kind + "_coral[waterlogged=true]");
            c.set(1, height, 0, kind + "_coral_fan[waterlogged=true]");
        }
    }

    private static MapSpec amberCanyon() {
        return new MapSpec("amber_canyon", "Amber Canyon", "CANYON", false)
                .hazard(Hazard.VOID)
                .layout(Layout.DIAGONAL)
                .style(Style.of("surface=red_sand", "soil=red_sandstone", "path=smooth_red_sandstone", "wall=cut_red_sandstone", "aged=red_sandstone", "trim=chiseled_red_sandstone",
                        "pillar=stripped_acacia_log", "plank=acacia_planks", "floor=smooth_red_sandstone", "roof=acacia", "fence=acacia_fence", "glass=orange_stained_glass_pane",
                        "glow=ochre_froglight", "accent=honeycomb_block", "log=acacia_log", "rail=red_sandstone_wall"))
                .strata("orange_terracotta", "yellow_terracotta", "orange_terracotta", "red_terracotta", "terracotta", "yellow_terracotta")
                .shape(a -> 0.93 - 0.07 * Math.abs(Math.sin(2.5 * a)))
                .profile((x, z, d, n) -> 4 + 5 * Math.floor(Math.min(3, Math.max(0, d * 5.2 - 2 + n))))
                .centerProfile((x, z, d, n) -> 4 + 5 * Math.floor(Math.max(0, Math.min(2, 2.6 - d * 3.6))))
                .bridge(new BridgeStyle(Form.HUMPS, "smooth_red_sandstone", "red_sandstone_slab", "stripped_acacia_wood", "red_sandstone_wall", "acacia_log", "ochre_froglight"))
                .trees(Tree.ACACIA, Tree.DEAD, Tree.ACACIA)
                .plants(0.08, "dead_bush", "short_dry_grass", "tall_dry_grass")
                .caves("honeycomb_block", "orange_stained_glass").crop("pumpkin")
                .animals("COW", "COW", "RABBIT", "CHICKEN", "GOAT")
                .slots(MapKit.slots("SPAWN", 180, 0.04, "LANDMARK", -65, 0.55, "VILLAGE", 180, 0.55, "FARM", 60, 0.5, "MINE", 115, 0.5, "MINE2", -125, 0.5))
                .island(ctx -> {
                    MapKit.stronghold(ctx, ctx.on("LANDMARK"), Roof.PYRAMID);
                    if (ctx.large()) {
                        Canvas c = ctx.on("VILLAGE");
                        ctx.arch().mineHead(c, 12);
                        c.fill(3, 0, -5, 6, 0, 2, "acacia_planks");
                        c.set(5, 1, 1, "barrel");
                        c.set(5, 1, 0, "crafting_table");
                        c.set(5, 1, -1, "furnace[facing=west]");
                    }
                    ctx.scatter(ctx.scale(10, 3), 1, 0.85, s -> s.fill(0, 1, 0, 0, 2 + ctx.random().nextInt(2), 0, "cactus"));
                })
                .center(ctx -> {
                    Canvas core = MapKit.core(ctx);
                    int half = ctx.scale(10, 5);
                    if (half >= 10) {
                        ctx.arch().keep(core, half, 14, Roof.PYRAMID, true);
                        MapKit.corners(ctx, half - 2, 1, "rare");
                        ctx.chest(core, 0, 8, 0, "epic");
                        core.set(0, 1, 0, "enchanting_table");
                    } else {
                        ctx.arch().temple(core, half, half, 5);
                        MapKit.corners(ctx, half - 2, 2, "rare");
                        core.set(0, 2, 0, "enchanting_table");
                    }
                    MapKit.field(ctx, ctx.scale(20, 10), ctx.scale(8, 4), "common");
                });
    }
}
