package com.mineplexbridges.generator.arch;

import com.mineplexbridges.generator.block.Canvas;

import java.util.SplittableRandom;

/** Trees and other large plants. Tree methods return the number of log blocks they placed. */
public final class Flora {

    public enum Tree { OAK, BIRCH, SPRUCE, PINE, JUNGLE, ACACIA, DARK_OAK, CHERRY, PALE_OAK, MANGROVE, PALM, CHORUS, MUSHROOM, DEAD, FLOWERING, GOLDEN, WARPED, CRIMSON }

    private Flora() {
    }

    /** Log block used when an island needs extra timber beyond its grown trees. */
    public static String woodFor(java.util.List<Tree> trees) {
        return switch (trees.get(0)) {
            case BIRCH, GOLDEN -> "birch_log";
            case SPRUCE, PINE -> "spruce_log";
            case JUNGLE, PALM -> "jungle_log";
            case ACACIA -> "acacia_log";
            case DARK_OAK -> "dark_oak_log";
            case PALE_OAK -> "pale_oak_log";
            case MANGROVE -> "mangrove_log";
            case CHERRY -> "cherry_log";
            case WARPED -> "warped_stem";
            case CRIMSON -> "crimson_stem";
            default -> "oak_log";
        };
    }

    private static int log(Canvas c, int x, int y, int z, String log) {
        String current = c.get(x, y, z).name();
        c.set(x, y, z, log);
        return current.equals(c.volume().palette().state(c.volume().palette().id(log)).name()) ? 0 : 1;
    }

    private static void leaf(Canvas c, int x, int y, int z, String leaves) {
        String current = c.get(x, y, z).name();
        if (current.equals("air") || current.equals("snow") || current.endsWith("grass")) {
            c.set(x, y, z, leaves);
        }
    }

    private static void blob(Canvas c, SplittableRandom random, double cx, double cy, double cz, double rx, double ry, String leaves) {
        for (int y = (int) (cy - ry); y <= cy + ry; y++) {
            for (int x = (int) (cx - rx) - 1; x <= cx + rx + 1; x++) {
                for (int z = (int) (cz - rx) - 1; z <= cz + rx + 1; z++) {
                    double d = Math.pow((x - cx) / rx, 2) + Math.pow((y - cy) / ry, 2) + Math.pow((z - cz) / rx, 2);
                    if (d <= 1 - random.nextDouble() * 0.25) {
                        leaf(c, x, y, z, leaves);
                    }
                }
            }
        }
    }

    public static int tree(Canvas c, Tree kind, SplittableRandom random) {
        c.set(0, -1, 0, c.get(0, -1, 0).name().contains("grass_block") ? "dirt" : c.get(0, -1, 0).toString());
        return switch (kind) {
            case OAK -> round(c, random, "oak_log", "oak_leaves", 5 + random.nextInt(3), 2.8);
            case FLOWERING -> round(c, random, "oak_log", "flowering_azalea_leaves", 4 + random.nextInt(2), 2.8);
            case BIRCH -> round(c, random, "birch_log", "birch_leaves", 7 + random.nextInt(3), 2.3);
            case GOLDEN -> round(c, random, "birch_log", random.nextBoolean() ? "orange_stained_glass" : "yellow_stained_glass", 6 + random.nextInt(3), 2.6);
            case SPRUCE -> conifer(c, random, 10 + random.nextInt(5), 3.2);
            case PINE -> conifer(c, random, 7 + random.nextInt(3), 2.4);
            case JUNGLE -> jungle(c, random);
            case ACACIA -> leaning(c, random, "acacia_log", "acacia_leaves", 6 + random.nextInt(2), 3.2, 1.2);
            case DARK_OAK -> thick(c, random, "dark_oak_log", "dark_oak_leaves", 6 + random.nextInt(2), 4.2);
            case PALE_OAK -> {
                int logs = thick(c, random, "pale_oak_log", "pale_oak_leaves", 7 + random.nextInt(2), 4.2);
                for (int i = 0; i < 10; i++) {
                    int x = random.nextInt(9) - 4;
                    int z = random.nextInt(9) - 4;
                    for (int y = 9; y > 3; y--) {
                        if (c.isAir(x, y - 1, z) && c.get(x, y, z).name().equals("pale_oak_leaves")) {
                            c.set(x, y - 1, z, "pale_hanging_moss[tip=false]");
                            c.setIfAir(x, y - 2, z, "pale_hanging_moss");
                            break;
                        }
                    }
                }
                yield logs;
            }
            case CHERRY -> cherry(c, random);
            case MANGROVE -> {
                int logs = round(c, random, "mangrove_log", "mangrove_leaves", 7, 3.2);
                for (int d = 0; d < 4; d++) {
                    Canvas side = c.rotate(d);
                    side.set(1, 1, 0, "mangrove_roots");
                    side.foundation(2, 0, 0, 5, "mangrove_roots");
                }
                yield logs;
            }
            case PALM -> palm(c, random);
            case CHORUS -> chorus(c, random);
            case MUSHROOM -> {
                giantMushroom(c, random, 5 + random.nextInt(4), 3, random.nextBoolean());
                yield 0;
            }
            case DEAD -> dead(c, random);
            case WARPED -> fungus(c, random, "warped_stem", "warped_wart_block");
            case CRIMSON -> fungus(c, random, "crimson_stem", "nether_wart_block");
        };
    }

    private static int round(Canvas c, SplittableRandom random, String log, String leaves, int height, double radius) {
        blob(c, random, 0, height - 0.5, 0, radius, radius * 0.95, leaves);
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, log);
        }
        return logs;
    }

    private static int thick(Canvas c, SplittableRandom random, String log, String leaves, int height, double radius) {
        blob(c, random, 0.5, height + 0.5, 0.5, radius, 2.2, leaves);
        int logs = 0;
        for (int i = 0; i < 4; i++) {
            c.foundation(i & 1, -1, i >> 1, 4, "dirt");
            for (int y = 0; y < height; y++) {
                logs += log(c, i & 1, y, i >> 1, log);
            }
        }
        return logs;
    }

    private static int conifer(Canvas c, SplittableRandom random, int height, double radius) {
        for (int y = 3; y <= height + 1; y++) {
            double t = (height + 2 - y) / (double) height;
            double r = radius * t + (y % 2 == 0 ? 0.7 : -0.4);
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    if (x * x + z * z <= r * r && r > 0) {
                        leaf(c, x, y, z, "spruce_leaves");
                    }
                }
            }
        }
        leaf(c, 0, height + 1, 0, "spruce_leaves");
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, "spruce_log");
        }
        return logs;
    }

    private static int jungle(Canvas c, SplittableRandom random) {
        int height = 11 + random.nextInt(5);
        blob(c, random, 0, height, 0, 4.6, 2.2, "jungle_leaves");
        blob(c, random, 2, height - 4, 1, 2.6, 1.4, "jungle_leaves");
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, "jungle_log");
        }
        logs += log(c, 1, height - 5, 0, "jungle_log[axis=x]");
        for (int d = 0; d < 4; d++) {
            for (int y = 1; y < height - 3; y++) {
                if (random.nextInt(3) > 0 && c.isAir(0, y, d == 0 ? 1 : -1)) {
                    c.set(0, y, d == 0 ? 1 : -1, d == 0 ? "vine[north=true]" : "vine[south=true]");
                }
            }
        }
        return logs;
    }

    private static int leaning(Canvas c, SplittableRandom random, String log, String leaves, int height, double rx, double ry) {
        int dx = random.nextBoolean() ? 1 : -1;
        int x = 0;
        int logs = 0;
        for (int y = 0; y < height; y++) {
            if (y > height / 2 && x != dx * 2) {
                x += dx;
            }
            logs += log(c, x, y, 0, log);
        }
        blob(c, random, x, height, 0, rx, ry, leaves);
        logs += log(c, -dx, height - 3, 0, log);
        logs += log(c, -dx * 2, height - 2, 0, log);
        blob(c, random, -dx * 2, height - 1, 0, rx * 0.7, ry * 0.9, leaves);
        return logs;
    }

    private static int cherry(Canvas c, SplittableRandom random) {
        int height = 6 + random.nextInt(3);
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, "cherry_log");
        }
        for (int side = -1; side <= 1; side += 2) {
            int reach = 2 + random.nextInt(2);
            for (int i = 1; i <= reach; i++) {
                logs += log(c, side * i, height - 3, 0, "cherry_log[axis=x]");
            }
            logs += log(c, side * reach, height - 2, 0, "cherry_log");
            blob(c, random, side * reach, height - 0.5, 0, 3.4, 1.9, "cherry_leaves");
        }
        blob(c, random, 0, height + 0.5, 0, 3.6, 2.2, "cherry_leaves");
        for (int i = 0; i < 14; i++) {
            int x = random.nextInt(11) - 5;
            int z = random.nextInt(11) - 5;
            for (int y = 2; y > -3; y--) {
                if (c.isAir(x, y, z) && c.get(x, y - 1, z).name().equals("grass_block")) {
                    c.set(x, y, z, "pink_petals[flower_amount=" + (1 + random.nextInt(4)) + "]");
                    break;
                }
            }
        }
        return logs;
    }

    private static int palm(Canvas c, SplittableRandom random) {
        int height = 7 + random.nextInt(4);
        int lean = random.nextBoolean() ? 1 : -1;
        int x = 0;
        int logs = 0;
        for (int y = 0; y < height; y++) {
            x = (int) Math.round(lean * Math.pow(y / (double) height, 2) * 3);
            logs += log(c, x, y, 0, "jungle_log");
        }
        leaf(c, x, height, 0, "jungle_leaves");
        for (int d = 0; d < 8; d++) {
            double angle = d * Math.PI / 4;
            for (int i = 1; i <= 4; i++) {
                int px = x + (int) Math.round(Math.cos(angle) * i);
                int pz = (int) Math.round(Math.sin(angle) * i);
                leaf(c, px, height + (i <= 1 ? 1 : i == 2 ? 1 : i == 3 ? 0 : -1), pz, "jungle_leaves");
                if (i >= 2) {
                    leaf(c, px, height + (i == 2 ? 0 : i == 3 ? -1 : -2) + 1, pz, "jungle_leaves");
                }
            }
        }
        return logs;
    }

    private static int chorus(Canvas c, SplittableRandom random) {
        int height = 7 + random.nextInt(4);
        c.set(0, -1, 0, "end_stone");
        for (int y = 0; y < height; y++) {
            c.set(0, y, 0, "chorus_plant[down=true,up=true]");
        }
        c.set(0, height, 0, "chorus_flower[age=5]");
        for (int d = 0; d < 3; d++) {
            Canvas arm = c.rotate(d + random.nextInt(2));
            int y = 3 + d * 2;
            arm.set(1, y, 0, "chorus_plant[up=true,west=true]");
            arm.set(1, y + 1, 0, "chorus_plant[down=true,up=true]");
            arm.set(1, y + 2, 0, "chorus_flower[age=5]");
        }
        return 0;
    }

    private static int dead(Canvas c, SplittableRandom random) {
        int height = 5 + random.nextInt(3);
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, "oak_log");
        }
        for (int d = 0; d < 3; d++) {
            Canvas arm = c.rotate(d + random.nextInt(2));
            int y = height - 1 - d;
            logs += log(arm, 1, y, 0, "oak_log[axis=x]");
            logs += log(arm, 2, y + 1, 0, "oak_log");
        }
        return logs;
    }

    private static int fungus(Canvas c, SplittableRandom random, String stem, String cap) {
        int height = 7 + random.nextInt(4);
        int logs = 0;
        for (int y = 0; y < height; y++) {
            logs += log(c, 0, y, 0, stem);
        }
        for (int y = height - 3; y <= height + 1; y++) {
            double r = y == height + 1 ? 1.2 : 1.6 + (height + 1 - y) * 0.55;
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d <= r && (d > r - 1.3 || y >= height)) {
                        c.setIfAir(x, y, z, random.nextInt(14) == 0 ? "shroomlight" : cap);
                    }
                }
            }
        }
        return logs;
    }

    public static void giantMushroom(Canvas c, SplittableRandom random, int height, int radius, boolean red) {
        String cap = red ? "red_mushroom_block" : "brown_mushroom_block";
        int stemRadius = radius >= 6 ? 1 : 0;
        for (int x = -stemRadius; x <= stemRadius; x++) {
            for (int z = -stemRadius; z <= stemRadius; z++) {
                c.foundation(x, -1, z, 6, "mushroom_stem");
                c.fill(x, 0, z, x, height, z, "mushroom_stem");
            }
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double d = Math.sqrt(x * x + z * z) / radius;
                if (d > 1.05) {
                    continue;
                }
                double curve = Math.sqrt(Math.max(0, 1 - d * d));
                int top = height + 1 + (int) Math.round(curve * radius * (red ? 0.75 : 0.25));
                int bottom = Math.max(height - 1, top - (red ? 2 : 1));
                for (int y = bottom; y <= top; y++) {
                    boolean spot = red && random.nextInt(9) == 0 && y == top;
                    c.set(x, y, z, spot ? "mushroom_stem" : cap);
                }
                if (d > 0.35 && d < 0.75 && random.nextInt(12) == 0) {
                    c.setIfAir(x, bottom - 1, z, "shroomlight");
                }
            }
        }
    }
}
