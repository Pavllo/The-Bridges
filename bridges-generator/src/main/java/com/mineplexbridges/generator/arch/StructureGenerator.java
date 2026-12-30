package com.mineplexbridges.generator.arch;

import com.mineplexbridges.generator.Noise;
import com.mineplexbridges.generator.block.Canvas;

/**
 * Reusable architectural primitives. Everything is drawn in local coordinates on a {@link Canvas},
 * using only the roles of the map's {@link Style}.
 */
public final class StructureGenerator {

    public enum Roof { BATTLEMENT, CONE, PYRAMID, DOME, FLAT, SPIKE }

    private final Style style;
    private final Noise noise;

    public StructureGenerator(Style style, Noise noise) {
        this.style = style;
        this.noise = noise;
    }

    public Style style() {
        return style;
    }

    // ---------------------------------------------------------------- walls and surfaces

    /** Masonry that weathers toward the ground: aged stone is common at the base and fades out with height. */
    public String masonry(Canvas c, int x, int y, int z, int height) {
        double weathering = 0.45 * (1.0 - Math.min(1.0, y / (double) Math.max(4, height)));
        return noise.hash(c.worldX(x, z), c.worldY(y), c.worldZ(x, z)) < weathering ? style.aged() : style.wall();
    }

    public void wall(Canvas c, int x1, int z1, int x2, int z2, int height) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (steps == 0 ? 0 : (x2 - x1) * i / steps);
            int z = z1 + (steps == 0 ? 0 : (z2 - z1) * i / steps);
            c.foundation(x, -1, z, 14, style.wall());
            for (int y = 0; y < height; y++) {
                c.set(x, y, z, y == height - 1 ? style.trim() : masonry(c, x, y, z, height));
            }
        }
    }

    public void battlements(Canvas c, int x1, int z1, int x2, int z2, int y) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
        for (int i = 0; i <= steps; i += 2) {
            int x = x1 + (steps == 0 ? 0 : (x2 - x1) * i / steps);
            int z = z1 + (steps == 0 ? 0 : (z2 - z1) * i / steps);
            c.set(x, y, z, style.wall());
        }
    }

    public void pillar(Canvas c, int x, int z, int height) {
        c.foundation(x, -1, z, 14, style.wall());
        c.set(x, 0, z, style.trim());
        for (int y = 1; y < height; y++) {
            c.set(x, y, z, style.pillar());
        }
        c.set(x, height, z, style.trim());
    }

    /** A broken column with a slanted top, for ruins. */
    public void brokenPillar(Canvas c, int x, int z, int height) {
        c.foundation(x, -1, z, 14, style.wall());
        c.fill(x, 0, z, x + 1, 0, z + 1, style.trim());
        for (int i = 0; i < 4; i++) {
            int px = x + (i & 1);
            int pz = z + (i >> 1);
            for (int y = 1; y < height - i; y++) {
                c.set(px, y, pz, style.pillar());
            }
        }
    }

    /** An arch in the X direction: opening from -half..half, crown at the given height. */
    public void arch(Canvas c, int half, int height, int depth) {
        for (int z = 0; z < depth; z++) {
            for (int side = -1; side <= 1; side += 2) {
                int x = side * (half + 1);
                c.foundation(x, -1, z, 14, style.wall());
                c.foundation(x + side, -1, z, 14, style.wall());
                for (int y = 0; y <= height; y++) {
                    c.set(x, y, z, masonry(c, x, y, z, height));
                    if (y < height - 1) {
                        c.set(x + side, y, z, style.trim());
                    }
                }
                c.set(side * half, height, z, style.wall());
                c.set(side * half, height - 1, z, c.volume().palette().registry().exists(stairs(style.wall())) ? stairs(style.wall()) + "[half=top,facing=" + (side < 0 ? "west" : "east") + "]" : style.wall());
            }
            for (int x = -half - 1; x <= half + 1; x++) {
                c.set(x, height + 1, z, style.trim());
            }
            c.set(0, height + 1, z, style.accent());
        }
    }

    /** Stair block of a masonry family: stone_bricks becomes stone_brick_stairs. */
    public static String stairs(String block) {
        return family(block) + "_stairs";
    }

    public static String slab(String block) {
        return family(block) + "_slab";
    }

    private static String family(String block) {
        String base = block.indexOf('[') < 0 ? block : block.substring(0, block.indexOf('['));
        if (base.endsWith("_planks")) {
            return base.substring(0, base.length() - 7);
        }
        if (base.endsWith("bricks") || base.endsWith("tiles")) {
            return base.substring(0, base.length() - 1);
        }
        if (base.equals("quartz_block") || base.equals("purpur_block")) {
            return base.substring(0, base.length() - 6);
        }
        return base;
    }

    /** Two gate towers joined by an arch, facing north. */
    public void gatehouse(Canvas c, int half, int height, Roof roof) {
        arch(c, half, height - 2, 3);
        for (int side = -1; side <= 1; side += 2) {
            squareTower(c.at(side * (half + 4), 0, 1), 2, height + 3, roof);
            lamp(c.at(side * (half + 1), 0, -2), 3);
        }
        c.fill(-half - 1, height, 0, half + 1, height, 2, style.floor());
        battlements(c, -half - 1, 0, half + 1, 0, height + 1);
        battlements(c, -half - 1, 2, half + 1, 2, height + 1);
    }

    // ---------------------------------------------------------------- towers and roofs

    public void squareTower(Canvas c, int half, int height, Roof roof) {
        c.foundation(-half, -1, -half, half, half, 14, style.wall());
        for (int y = 0; y <= height; y++) {
            for (int x = -half; x <= half; x++) {
                for (int z = -half; z <= half; z++) {
                    boolean edge = Math.abs(x) == half || Math.abs(z) == half;
                    boolean corner = Math.abs(x) == half && Math.abs(z) == half;
                    if (corner) {
                        c.set(x, y, z, style.trim());
                    } else if (edge) {
                        boolean slit = y % 6 >= 2 && y % 6 <= 3 && (x == 0 || z == 0) && y > 3;
                        c.set(x, y, z, slit ? style.glass() : masonry(c, x, y, z, height));
                    } else {
                        c.set(x, y, z, y % 6 == 0 ? style.floor() : "air");
                    }
                }
            }
            if (half >= 2 && y > 0) {
                c.set(half - 1, y, half - 1, "ladder[facing=north]");
            }
            if (half >= 2 && y % 6 == 5) {
                c.set(0, y, 0, hanging(style.lamp()));
            }
        }
        c.clear(0, 1, -half, 0, 2, -half);
        roof(c.at(0, height + 1, 0), half, roof);
    }

    public void roundTower(Canvas c, int radius, int height, Roof roof) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > radius + 0.4) {
                    continue;
                }
                c.foundation(x, -1, z, 16, style.wall());
                boolean edge = d > radius - 0.7;
                for (int y = 0; y <= height; y++) {
                    if (edge) {
                        boolean band = y % 7 == 6;
                        boolean slit = y > 3 && y % 7 >= 2 && y % 7 <= 3 && (x == 0 || z == 0);
                        c.set(x, y, z, slit ? style.glass() : band ? style.trim() : masonry(c, x, y, z, height));
                    } else {
                        c.set(x, y, z, y % 7 == 0 ? style.floor() : "air");
                    }
                }
            }
        }
        spiralStairs(c, Math.max(1, radius - 2), 1, height);
        for (int y = 5; y < height; y += 7) {
            c.set(0, y, 0, hanging(style.lamp()));
        }
        c.clear(0, 1, -radius, 0, 3, -radius);
        if (radius >= 4) {
            c.clear(-1, 1, -radius, 1, 2, -radius + 1);
        }
        roof(c.at(0, height + 1, 0), radius, roof);
    }

    /** A walkable spiral of full steps around the inside of a tower, with headroom carved through each floor. */
    public void spiralStairs(Canvas c, int radius, int fromY, int toY) {
        int perimeter = 8 * radius;
        for (int y = fromY; y <= toY; y++) {
            int[] p = squareSpiral(radius, (y - fromY) % perimeter);
            for (int h = 1; h <= 3; h++) {
                if (y + h <= toY + 1) {
                    c.set(p[0], y + h, p[1], "air");
                }
            }
            c.set(p[0], y, p[1], style.trim());
        }
    }

    private static int[] squareSpiral(int r, int i) {
        int side = 2 * r;
        int leg = i / side;
        int along = i % side;
        return switch (leg) {
            case 0 -> new int[] {-r + along, r};
            case 1 -> new int[] {r, r - along};
            case 2 -> new int[] {r - along, -r};
            default -> new int[] {-r, -r + along};
        };
    }

    public void roof(Canvas c, int radius, Roof roof) {
        switch (roof) {
            case CONE -> {
                double r = radius + 1;
                for (int y = 0; r > 0.4; y++) {
                    c.ring(0, y, 0, r, 1.6, style.roofBlock());
                    r -= y % 2 == 0 ? 0.45 : 0.75;
                    if (r <= 0.4) {
                        c.set(0, y + 1, 0, style.trim());
                        c.set(0, y + 2, 0, "lightning_rod");
                    }
                }
            }
            case PYRAMID -> hipRoof(c, -radius - 1, -radius - 1, radius + 1, radius + 1);
            case DOME -> dome(c, radius, style.trim(), style.accent());
            case SPIKE -> {
                for (int i = 0; i <= radius; i++) {
                    c.fill(-radius + i, i * 2, -radius + i, radius - i, i * 2 + 1, radius - i, i % 2 == 0 ? style.wall() : style.trim());
                }
                c.fill(0, radius * 2 + 2, 0, 0, radius * 2 + 5, 0, style.accent());
            }
            case FLAT -> c.fill(-radius, 0, -radius, radius, 0, radius, style.roofSlab());
            case BATTLEMENT -> {
                boolean wide = radius >= 3;
                for (int x = -radius - 1; x <= radius + 1; x++) {
                    for (int z = -radius - 1; z <= radius + 1; z++) {
                        double d = Math.max(Math.abs(x), Math.abs(z));
                        if (wide && Math.sqrt(x * x + z * z) > radius + 1.4) {
                            continue;
                        }
                        c.set(x, -1, z, style.floor());
                        boolean rim = d == radius + 1 || wide && Math.sqrt(x * x + z * z) > radius + 0.4;
                        if (rim) {
                            c.set(x, 0, z, style.trim());
                            if (Math.floorMod(x + z, 2) == 0) {
                                c.set(x, 1, z, style.wall());
                            }
                        }
                    }
                }
                c.set(1, -1, 1, "air");
            }
            default -> throw new IllegalStateException();
        }
    }

    /** Half sphere shell with ribs. */
    public void dome(Canvas c, int radius, String shell, String ribs) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = 0; y <= radius; y++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d <= radius + 0.4 && d > radius - 0.8) {
                        c.set(x, y, z, x == 0 || z == 0 || Math.abs(x) == Math.abs(z) || y == 0 ? ribs : shell);
                    }
                }
            }
        }
        c.set(0, radius + 1, 0, ribs);
    }

    public void hipRoof(Canvas c, int x1, int z1, int x2, int z2) {
        for (int y = 0; x1 <= x2 && z1 <= z2; y++) {
            for (int x = x1; x <= x2; x++) {
                c.set(x, y, z1, style.roofStairs("south"));
                c.set(x, y, z2, style.roofStairs("north"));
            }
            for (int z = z1; z <= z2; z++) {
                c.set(x1, y, z, style.roofStairs("east"));
                c.set(x2, y, z, style.roofStairs("west"));
            }
            if (x2 - x1 <= 1 || z2 - z1 <= 1) {
                c.fill(x1, y, z1, x2, y, z2, style.roofBlock());
                return;
            }
            for (int corner = 0; corner < 4; corner++) {
                c.set((corner & 1) == 0 ? x1 : x2, y, corner < 2 ? z1 : z2, style.roofSlab());
            }
            x1++;
            x2--;
            z1++;
            z2--;
        }
    }

    /** Gable roof whose ridge runs along Z. */
    public void gableRoof(Canvas c, int half, int z1, int z2) {
        for (int i = 0; i <= half + 1; i++) {
            int x = half + 1 - i;
            for (int z = z1 - 1; z <= z2 + 1; z++) {
                if (x == 0) {
                    c.set(0, i, z, style.roofSlab());
                    c.set(0, i - 1, z, style.roofBlock());
                } else {
                    c.set(-x, i, z, style.roofStairs("east"));
                    c.set(x, i, z, style.roofStairs("west"));
                }
            }
            for (int fill = -x + 1; fill <= x - 1; fill++) {
                c.set(fill, i, z1, style.plank());
                c.set(fill, i, z2, style.plank());
            }
        }
    }

    // ---------------------------------------------------------------- buildings

    /** A furnished cottage or hall with its door facing north. */
    public void house(Canvas c, int half, int depth, int height) {
        int back = depth - 1;
        c.foundation(-half, -1, 0, half, back, 14, style.wall());
        c.fill(-half, 0, 0, half, 0, back, style.floor());
        c.clear(-half, 1, 0, half, height + half, back);
        for (int x = -half; x <= half; x++) {
            for (int z = 0; z <= back; z++) {
                boolean edge = Math.abs(x) == half || z == 0 || z == back;
                boolean corner = Math.abs(x) == half && (z == 0 || z == back);
                if (!edge) {
                    continue;
                }
                for (int y = 1; y <= height; y++) {
                    boolean window = !corner && y >= 2 && y <= 3 && (Math.abs(x) == half ? z % 4 == 2 : Math.abs(x) % 4 == 2);
                    String block = corner ? style.pillar() : y == 1 ? style.wall() : window ? style.glass() : y == height ? style.trim() : style.plank();
                    c.set(x, y, z, block);
                }
            }
        }
        c.clear(0, 1, 0, 0, 2, 0);
        if (half >= 4) {
            c.clear(-1, 1, 0, 1, 3, 0);
        }
        c.foundation(0, -1, -1, 6, style.wall());
        c.set(0, 0, -1, style.floor());
        c.set(-half + 1, 1, back - 1, "crafting_table");
        c.set(-half + 2, 1, back - 1, "furnace[facing=north]");
        c.set(half - 1, 1, back - 1, "bookshelf");
        c.set(half - 1, 2, back - 1, "bookshelf");
        c.set(half - 1, 1, back - 2, "barrel[facing=up]");
        c.set(0, height, depth / 2, hanging(style.lamp()));
        c.fill(-half + 1, height + 1, depth / 2, half - 1, height + 1, depth / 2, style.plank());
        gableRoof(c.at(0, height, 0), half, 0, back);
        c.set(0, height, depth / 2, hanging(style.lamp()));
    }

    /** A two storey keep with corner towers, a hall and roof access; the entrance faces north. */
    public void keep(Canvas c, int half, int height, Roof roof) {
        keep(c, half, height, roof, false);
    }

    public void keep(Canvas c, int half, int height, Roof roof, boolean fourDoors) {
        c.foundation(-half, -1, -half, half, half, 14, style.wall());
        c.fill(-half, 0, -half, half, 0, half, style.floor());
        c.clear(-half + 1, 1, -half + 1, half - 1, height, half - 1);
        for (int y = 1; y <= height; y++) {
            for (int i = -half; i <= half; i++) {
                boolean window = y % 6 >= 3 && y % 6 <= 4 && Math.floorMod(i, 4) == 2;
                boolean buttress = Math.floorMod(i, 4) == 0;
                String block = y == height || y == height / 2 ? style.trim() : window ? style.glass() : masonry(c, i, y, -half, height);
                c.set(i, y, -half, block);
                c.set(i, y, half, block);
                c.set(-half, y, i, block);
                c.set(half, y, i, block);
                if (buttress && y < height - 2) {
                    c.set(i, y, -half - 1, style.trim());
                    c.set(i, y, half + 1, style.trim());
                    c.set(-half - 1, y, i, style.trim());
                    c.set(half + 1, y, i, style.trim());
                }
            }
        }
        int mid = height / 2;
        c.fill(-half + 1, mid, -half + 1, half - 1, mid, half - 1, style.floor());
        c.fill(-half + 1, height, -half + 1, half - 1, height, half - 1, style.floor());
        // A straight flight on the west wall for the first storey and on the east wall for the second.
        flight(c, -half + 1, half - 1, mid);
        flight(c.at(0, mid, 0).rotate(2), -half + 1, half - 1, height - mid);
        for (int d = 0; d < 4; d++) {
            Canvas side = c.rotate(d);
            if (fourDoors || d % 2 == 0) {
                side.clear(-1, 1, -half - 1, 1, 3, -half);
                side.set(-1, 3, -half, "air");
            }
            side.set(half - 2, mid - 1, 0, hanging(style.lamp()));
            side.set(half - 3, height - 1, half - 3, hanging(style.lamp()));
            battlements(side, -half, -half, half, -half, height + 2);
            side.fill(-half, height + 1, -half, half, height + 1, -half, style.wall());
            side.foundation(0, -1, -half - 1, 5, style.wall());
        }
        for (int corner = 0; corner < 4; corner++) {
            int cx = (corner & 1) == 0 ? -half : half;
            int cz = corner < 2 ? -half : half;
            turret(c.at(cx, 0, cz), 2, height + 5, roof);
        }
    }

    /** One straight staircase along x, climbing toward -Z from z = start. */
    private void flight(Canvas c, int x, int start, int rise) {
        for (int i = 0; i < rise; i++) {
            int z = start - 2 - i;
            for (int w = 0; w < 2; w++) {
                c.set(x + w, i + 1, z, style.trim());
                for (int h = 2; h <= 4; h++) {
                    if (i + h <= rise + 3) {
                        c.set(x + w, i + h, z, "air");
                    }
                }
            }
        }
    }

    /** A solid ornamental turret. */
    public void turret(Canvas c, int radius, int height, Roof roof) {
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= radius * radius + 1) {
                    c.foundation(x, -1, z, 14, style.wall());
                    for (int y = 0; y <= height; y++) {
                        c.set(x, y, z, y % 6 == 5 ? style.trim() : masonry(c, x, y, z, height));
                    }
                }
            }
        }
        roof(c.at(0, height + 1, 0), radius, roof);
    }

    /** Open colonnade with a pediment, entrance on every side. */
    public void temple(Canvas c, int halfX, int halfZ, int height) {
        platform(c, halfX + 2, halfZ + 2, 2);
        Canvas top = c.at(0, 2, 0);
        for (int x = -halfX; x <= halfX; x += 3) {
            pillarOn(top, x, -halfZ, height);
            pillarOn(top, x, halfZ, height);
        }
        for (int z = -halfZ + 3; z < halfZ; z += 3) {
            pillarOn(top, -halfX, z, height);
            pillarOn(top, halfX, z, height);
        }
        top.fill(-halfX - 1, height + 1, -halfZ - 1, halfX + 1, height + 1, halfZ + 1, style.trim());
        for (int i = 0; i <= halfX + 1; i++) {
            top.fill(-halfX - 1 + i, height + 2 + i / 2, -halfZ - 1, halfX + 1 - i, height + 2 + i / 2, halfZ + 1, i % 2 == 0 ? style.wall() : style.roofBlock());
        }
        top.fill(-1, height + 1, -1, 1, height + 1, 1, style.glow());
    }

    private void pillarOn(Canvas c, int x, int z, int height) {
        c.set(x, 0, z, style.trim());
        c.fill(x, 1, z, x, height - 1, z, style.pillar());
        c.set(x, height, z, style.trim());
    }

    /** A stepped plinth: each layer is one block high and one block smaller, so it is walkable from every side. */
    public void platform(Canvas c, int halfX, int halfZ, int layers) {
        c.foundation(-halfX, -1, -halfZ, halfX, halfZ, 14, style.wall());
        for (int y = 0; y < layers; y++) {
            for (int x = -halfX + y; x <= halfX - y; x++) {
                for (int z = -halfZ + y; z <= halfZ - y; z++) {
                    boolean rim = Math.abs(x) == halfX - y || Math.abs(z) == halfZ - y;
                    c.set(x, y, z, rim ? style.trim() : style.floor());
                }
            }
        }
    }

    public void roundPlatform(Canvas c, double radius, int layers) {
        int r = (int) Math.ceil(radius);
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (x * x + z * z <= radius * radius) {
                    c.foundation(x, -1, z, 14, style.wall());
                }
            }
        }
        for (int y = 0; y < layers; y++) {
            c.disc(0, y, 0, radius - y, style.floor());
            c.ring(0, y, 0, radius - y, 1, style.trim());
        }
    }

    /** Ziggurat with a stairway on all four sides and a chamber inside. */
    public void ziggurat(Canvas c, int half, int stepHeight, int steps) {
        c.foundation(-half, -1, -half, half, half, 14, style.wall());
        int stepDepth = Math.max(stepHeight, (half - 3) / steps);
        for (int s = 0; s < steps; s++) {
            int r = half - s * stepDepth;
            for (int y = 0; y < stepHeight; y++) {
                int yy = s * stepHeight + y;
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        boolean rim = Math.max(Math.abs(x), Math.abs(z)) == r;
                        c.set(x, yy, z, rim && y == stepHeight - 1 ? style.trim() : masonry(c, x, yy, z, steps * stepHeight));
                    }
                }
            }
        }
        int top = steps * stepHeight;
        for (int d = 0; d < 4; d++) {
            Canvas side = c.rotate(d);
            for (int y = 0; y < top; y++) {
                int z = half - stepDepth * (steps - 1) + top - 1 - y;
                for (int x = -2; x <= 2; x++) {
                    side.foundation(x, y - 1, z, y + 14, style.wall());
                    side.set(x, y, z, Math.abs(x) == 2 ? style.trim() : style.floor());
                    side.clear(x, y + 1, z, x, y + 3, z);
                }
            }
        }
        c.fill(-3, 1, -3, 3, 4, 3, "air");
        c.set(0, 4, 0, style.glow());
    }

    // ---------------------------------------------------------------- landmarks

    public void lamp(Canvas c, int height) {
        c.foundation(0, -1, 0, 8, style.wall());
        c.set(0, 0, 0, style.trim());
        for (int y = 1; y < height; y++) {
            c.set(0, y, 0, style.fence());
        }
        c.set(0, height, 0, style.lamp());
    }

    public static String hanging(String lamp) {
        return lamp.endsWith("lantern") && !lamp.equals("sea_lantern") && !lamp.equals("jack_o_lantern") ? lamp + "[hanging=true]" : lamp;
    }

    public void chain(Canvas c, int x, int fromY, int z, int length, String chainBlock) {
        for (int i = 0; i < length; i++) {
            c.setIfAir(x, fromY - i, z, chainBlock);
        }
    }

    /** Falling water from a lip; ends on whatever is below. */
    public void waterfall(Canvas c, int width, int drop) {
        for (int x = 0; x < width; x++) {
            c.set(x, 0, 0, "water");
            for (int y = 1; y <= drop; y++) {
                if (!c.isAir(x, -y, 0)) {
                    break;
                }
                c.set(x, -y, 0, "water[level=8]");
            }
        }
    }

    /** A cog in the XY plane. */
    public void gear(Canvas c, int radius, String rim, String hub) {
        int r = radius + 2;
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                double d = Math.sqrt(x * x + y * y);
                double angle = Math.atan2(y, x);
                boolean tooth = Math.cos(angle * 8) > 0.2 && d <= radius + 1.6 && d > radius;
                boolean ring = d <= radius && d > radius - 1.8;
                boolean spoke = d <= radius && (x == 0 || y == 0 || Math.abs(x) == Math.abs(y));
                if (d <= 1.5) {
                    c.set(x, y, 0, hub);
                } else if (tooth || ring || spoke) {
                    c.set(x, y, 0, rim);
                }
            }
        }
    }

    /** A sailing ship pointing north, waterline at y = 0. */
    public void ship(Canvas c, int length, String hull, String deck, String mast, String sail) {
        int half = length / 2;
        int beam = Math.max(3, length / 6);
        for (int z = -half; z <= half; z++) {
            double t = Math.abs(z) / (double) half;
            double taper = z < 0 ? Math.sqrt(Math.max(0, 1 - t * t)) : Math.min(1, 1.25 - t * 0.5);
            int width = (int) Math.round(beam * taper);
            int raise = z < 0 ? (t > 0.75 ? 2 : 0) : (t > 0.55 ? 3 : 0);
            for (int x = -width; x <= width; x++) {
                for (int y = -2; y <= 2 + raise; y++) {
                    boolean side = Math.abs(x) == width;
                    boolean bottom = Math.abs(x) <= width - Math.max(0, -y) && y == -2;
                    if (side && y >= -1 || bottom) {
                        c.set(x, y, z, hull);
                    } else if (Math.abs(x) < width) {
                        c.set(x, y, z, y == 1 + raise ? deck : y > 1 + raise || y >= 0 && raise == 0 ? "air" : hull);
                    }
                }
                if (Math.abs(x) < width && raise == 0) {
                    c.set(x, 0, z, deck);
                }
            }
        }
        for (int m = -1; m <= 1; m += 2) {
            int z = m * half / 3;
            int height = m < 0 ? length * 2 / 3 : length / 2;
            c.fill(0, 1, z, 0, height, z, mast);
            for (int level = 1; level <= 2; level++) {
                int yard = height * level / 2 - 1;
                int span = beam + 2 - level;
                for (int x = -span; x <= span; x++) {
                    c.set(x, yard, z - 1, mast.contains("log") ? mast + "[axis=x]" : mast);
                    for (int y = 1; y <= height / 2 - 3; y++) {
                        c.set(x, yard - y, z - 1 - (y > 1 && y < height / 2 - 3 ? 1 : 0), sail);
                    }
                }
            }
            c.set(0, height + 1, z, style.lamp());
        }
        c.line(0, 3, -half, 0, 5, -half - 4, mast);
    }

    /** A balloon airship moored at y = 0, pointing north. */
    public void airship(Canvas c, int length, String envelope, String stripe) {
        double r = length / 5.0;
        double cy = r + 6;
        for (int z = -length / 2; z <= length / 2; z++) {
            double t = 2.0 * z / length;
            double radius = r * Math.sqrt(Math.max(0, 1 - t * t));
            for (int x = (int) -radius; x <= radius; x++) {
                for (int y = (int) -radius; y <= radius; y++) {
                    double d = Math.sqrt(x * x + y * y);
                    if (d <= radius && (d > radius - 1.5 || Math.abs(t) > 0.85)) {
                        c.set(x, (int) (cy + y), z, Math.floorMod(z, 6) < 2 ? stripe : envelope);
                    }
                }
            }
        }
        int gondola = length / 4;
        c.fill(-2, 0, -gondola, 2, 0, gondola, style.floor());
        for (int z = -gondola; z <= gondola; z++) {
            c.set(-3, 1, z, style.fence());
            c.set(3, 1, z, style.fence());
            c.set(-3, 0, z, style.trim());
            c.set(3, 0, z, style.trim());
        }
        for (int corner = 0; corner < 4; corner++) {
            int x = (corner & 1) == 0 ? -3 : 3;
            int z = corner < 2 ? -gondola : gondola;
            for (int y = 2; y < cy; y++) {
                c.setIfAir(x, y, z, "iron_chain");
            }
        }
        gear(c.at(0, (int) cy, length / 2 + 1), 3, style.trim(), style.accent());
    }

    /** Gate with two crossbeams, opening along Z. */
    public void torii(Canvas c, int half, int height, String post, String beam) {
        for (int side = -1; side <= 1; side += 2) {
            c.foundation(side * half, -1, 0, 10, "polished_andesite");
            c.set(side * half, 0, 0, "polished_andesite");
            c.fill(side * half, 1, 0, side * half, height, 0, post);
        }
        c.fill(-half - 1, height - 2, 0, half + 1, height - 2, 0, beam);
        c.fill(-half - 2, height + 1, 0, half + 2, height + 1, 0, beam);
        c.fill(-half - 2, height + 2, 0, half + 2, height + 2, 0, style.roofSlab());
        c.set(-half - 3, height + 2, 0, style.roofStairs("east"));
        c.set(half + 3, height + 2, 0, style.roofStairs("west"));
        c.set(0, height - 1, 0, style.accent());
        c.set(0, height, 0, style.accent());
    }

    /** Multi-tier pagoda with flared eaves; the ground floor is an open room entered from the north or south. */
    public void pagoda(Canvas c, int half, int tiers) {
        platform(c, half + 2, half + 2, 1);
        int y = 1;
        for (int t = 0; t < tiers; t++) {
            int r = half - t;
            if (r < 2) {
                break;
            }
            int wallHeight = t == 0 ? 5 : 4;
            for (int h = 0; h < wallHeight; h++) {
                for (int i = -r; i <= r; i++) {
                    boolean post = Math.abs(i) == r || Math.abs(i) == 2 && r > 3;
                    String block = post ? style.pillar() : h >= 1 && h <= 2 ? style.glass() : style.plank();
                    c.set(i, y + h, -r, block);
                    c.set(i, y + h, r, block);
                    c.set(-r, y + h, i, block);
                    c.set(r, y + h, i, block);
                }
            }
            if (t == 0) {
                c.clear(-1, y, -r, 1, y + 2, -r);
                c.clear(-1, y, r, 1, y + 2, r);
            }
            c.set(0, y + wallHeight - 1, 0, hanging(style.lamp()));
            y += wallHeight;
            for (int e = 0; e < 3; e++) {
                int ex = r + 2 - e;
                for (int i = -ex; i <= ex; i++) {
                    c.set(i, y + e / 2, -ex, e == 0 ? style.roofSlabTop() : style.roofStairs("south"));
                    c.set(i, y + e / 2, ex, e == 0 ? style.roofSlabTop() : style.roofStairs("north"));
                    c.set(-ex, y + e / 2, i, e == 0 ? style.roofSlabTop() : style.roofStairs("east"));
                    c.set(ex, y + e / 2, i, e == 0 ? style.roofSlabTop() : style.roofStairs("west"));
                }
            }
            for (int corner = 0; corner < 4; corner++) {
                c.set((corner & 1) == 0 ? -r - 2 : r + 2, y + 1, corner < 2 ? -r - 2 : r + 2, style.roofSlab());
            }
            c.fill(-r + 1, y, -r + 1, r - 1, y, r - 1, style.plank());
            y += 2;
        }
        int r = Math.max(1, half - tiers);
        hipRoof(c.at(0, y - 1, 0), -r - 1, -r - 1, r + 1, r + 1);
        c.fill(0, y + r + 1, 0, 0, y + r + 3, 0, "gold_block");
        c.set(0, y + r + 4, 0, "lightning_rod");
    }

    /** Leaning crystal made of a dense core and a bright tip. */
    public void crystal(Canvas c, int height, int radius, double leanX, double leanZ, String core, String shell) {
        for (int y = -3; y <= height; y++) {
            double r = radius * (1 - Math.max(0, y) / (double) (height + 1));
            int cx = (int) Math.round(leanX * y);
            int cz = (int) Math.round(leanZ * y);
            for (int x = (int) -Math.ceil(r); x <= Math.ceil(r); x++) {
                for (int z = (int) -Math.ceil(r); z <= Math.ceil(r); z++) {
                    double d = Math.abs(x) + Math.abs(z);
                    if (d <= r + 0.5) {
                        c.set(cx + x, y, cz + z, d < r - 0.8 ? core : shell);
                    }
                }
            }
        }
    }

    public void spike(Canvas c, int height, double radius, String block, String alternate) {
        for (int y = -3; y <= height; y++) {
            double r = radius * Math.pow(1 - Math.max(0, y) / (double) (height + 1), 0.8);
            int range = (int) Math.ceil(r);
            for (int x = -range; x <= range; x++) {
                for (int z = -range; z <= range; z++) {
                    if (x * x + z * z <= r * r + 0.2) {
                        c.set(x, y, z, noise.at(c.worldX(x, z) * 0.35, y * 0.25, c.worldZ(x, z) * 0.35) > 0.15 ? alternate : block);
                    }
                }
            }
        }
    }

    public void boulder(Canvas c, double size, String block, String alternate) {
        for (int x = -(int) size - 1; x <= size + 1; x++) {
            for (int y = -2; y <= size; y++) {
                for (int z = -(int) size - 1; z <= size + 1; z++) {
                    double d = Math.sqrt(x * x + y * y * 1.6 + z * z) + noise.at(c.worldX(x, z) * 0.5, y * 0.5, c.worldZ(x, z) * 0.5) * 0.8;
                    if (d <= size) {
                        c.set(x, y, z, noise.hash(c.worldX(x, z), y, c.worldZ(x, z)) < 0.3 ? alternate : block);
                    }
                }
            }
        }
    }

    /** Seated guardian statue facing north. */
    public void statue(Canvas c, int scale) {
        int s = Math.max(1, scale);
        c.foundation(-2 * s, -1, -2 * s, 2 * s, 2 * s, 12, style.wall());
        c.fill(-2 * s, 0, -2 * s, 2 * s, s - 1, 2 * s, style.trim());
        c.fill(-2 * s + 1, s, -s, 2 * s - 1, 3 * s, 2 * s - 1, style.wall());
        c.fill(-2 * s, s, -2 * s, -s, 2 * s, 0, style.wall());
        c.fill(s, s, -2 * s, 2 * s, 2 * s, 0, style.wall());
        c.fill(-2 * s, 3 * s + 1, -s + 1, 2 * s, 5 * s, s, style.wall());
        c.fill(-s, 5 * s + 1, -s, s, 7 * s, s, style.trim());
        c.set(-Math.max(1, s / 2), 6 * s, -s, style.glow());
        c.set(Math.max(1, s / 2), 6 * s, -s, style.glow());
        c.fill(-s, 7 * s + 1, -s, s, 7 * s + 1, s, style.accent());
    }

    public void telescope(Canvas c, int length) {
        roundPlatform(c, 5, 2);
        c.fill(-1, 2, -1, 1, 5, 1, style.trim());
        for (int i = -length / 3; i <= length; i++) {
            double r = i > length * 0.6 ? 2.6 : 1.8;
            int y = 8 + i / 2;
            for (int x = -3; x <= 3; x++) {
                for (int dy = -3; dy <= 3; dy++) {
                    double d = Math.sqrt(x * x + dy * dy);
                    if (d <= r && (d > r - 1.2 || i == length)) {
                        c.set(x, y + dy, -i, i == length && d <= r - 1 ? "light_blue_stained_glass" : i % 5 == 0 ? style.accent() : style.wall());
                    }
                }
            }
        }
    }

    public void clockTower(Canvas c, int half, int height) {
        squareTower(c, half, height, Roof.PYRAMID);
        for (int d = 0; d < 4; d++) {
            Canvas face = c.rotate(d).at(0, height - half - 1, -half - 1);
            for (int x = -half; x <= half; x++) {
                for (int y = -half; y <= half; y++) {
                    double dist = Math.sqrt(x * x + y * y);
                    if (dist <= half + 0.3) {
                        face.set(x, y, 0, dist > half - 0.8 ? style.accent() : "smooth_quartz");
                    }
                }
            }
            face.line(0, 0, -1, 0, half - 1, -1, "polished_blackstone");
            face.line(0, 0, -1, Math.max(1, half - 2), 0, -1, "polished_blackstone");
        }
    }

    /** Timber derrick with a hoist above a mine shaft. */
    public void mineHead(Canvas c, int height) {
        for (int side = -1; side <= 1; side += 2) {
            for (int z = -2; z <= 2; z += 4) {
                c.foundation(side * 3, -1, z, 10, style.log());
                for (int y = 0; y <= height; y++) {
                    int x = side * (3 - y * 2 / (height + 1));
                    c.set(x, y, z, style.log());
                }
            }
        }
        c.fill(-2, height, -2, 2, height, 2, style.plank());
        c.set(0, height + 1, 0, style.lamp());
        for (int y = height - 1; y > height - 4; y--) {
            c.set(0, y, 0, "iron_chain");
        }
    }
}
