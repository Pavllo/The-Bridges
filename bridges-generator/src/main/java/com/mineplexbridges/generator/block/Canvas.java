package com.mineplexbridges.generator.block;

/**
 * A drawing surface over a volume with its own origin and quarter-turn rotation.
 * All structures are drawn in local coordinates, where north (-Z) is "forward".
 */
public final class Canvas {

    private final BlockVolume volume;
    private final int ox;
    private final int oy;
    private final int oz;
    private final int turns;

    public Canvas(BlockVolume volume) {
        this(volume, 0, 0, 0, 0);
    }

    private Canvas(BlockVolume volume, int ox, int oy, int oz, int turns) {
        this.volume = volume;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.turns = Math.floorMod(turns, 4);
    }

    public BlockVolume volume() {
        return volume;
    }

    public int turns() {
        return turns;
    }

    public Canvas at(int x, int y, int z) {
        return new Canvas(volume, worldX(x, z), oy + y, worldZ(x, z), turns);
    }

    public Canvas rotate(int quarterTurns) {
        return new Canvas(volume, ox, oy, oz, turns + quarterTurns);
    }

    public int worldX(int x, int z) {
        return ox + switch (turns) {
            case 1 -> -z;
            case 2 -> -x;
            case 3 -> z;
            default -> x;
        };
    }

    public int worldZ(int x, int z) {
        return oz + switch (turns) {
            case 1 -> x;
            case 2 -> -z;
            case 3 -> -x;
            default -> z;
        };
    }

    public int worldY(int y) {
        return oy + y;
    }

    public void set(int x, int y, int z, String state) {
        StatePalette palette = volume.palette();
        volume.set(worldX(x, z), oy + y, worldZ(x, z), palette.rotate(palette.id(state), turns));
    }

    public BlockState get(int x, int y, int z) {
        return volume.state(worldX(x, z), oy + y, worldZ(x, z)).rotate(-turns);
    }

    public boolean isAir(int x, int y, int z) {
        return volume.get(worldX(x, z), oy + y, worldZ(x, z)) == 0;
    }

    public void setIfAir(int x, int y, int z, String state) {
        if (isAir(x, y, z)) {
            set(x, y, z, state);
        }
    }

    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, String state) {
        for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                    set(x, y, z, state);
                }
            }
        }
    }

    public void clear(int x1, int y1, int z1, int x2, int y2, int z2) {
        fill(x1, y1, z1, x2, y2, z2, "air");
    }

    public void walls(int x1, int y1, int z1, int x2, int y2, int z2, String state) {
        fill(x1, y1, z1, x2, y2, z1, state);
        fill(x1, y1, z2, x2, y2, z2, state);
        fill(x1, y1, z1, x1, y2, z2, state);
        fill(x2, y1, z1, x2, y2, z2, state);
    }

    public void disc(int cx, int y, int cz, double radius, String state) {
        int r = (int) Math.ceil(radius);
        for (int z = -r; z <= r; z++) {
            for (int x = -r; x <= r; x++) {
                if (x * x + z * z <= radius * radius + 0.3) {
                    set(cx + x, y, cz + z, state);
                }
            }
        }
    }

    public void cylinder(int cx, int y1, int cz, double radius, int y2, String state) {
        for (int y = y1; y <= y2; y++) {
            disc(cx, y, cz, radius, state);
        }
    }

    public void ring(int cx, int y, int cz, double radius, double thickness, String state) {
        int r = (int) Math.ceil(radius);
        double inner = radius - thickness;
        for (int z = -r; z <= r; z++) {
            for (int x = -r; x <= r; x++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= radius + 0.15 && d > inner + 0.15) {
                    set(cx + x, y, cz + z, state);
                }
            }
        }
    }

    public void ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz, String state) {
        for (int y = (int) Math.floor(cy - ry); y <= Math.ceil(cy + ry); y++) {
            for (int z = (int) Math.floor(cz - rz); z <= Math.ceil(cz + rz); z++) {
                for (int x = (int) Math.floor(cx - rx); x <= Math.ceil(cx + rx); x++) {
                    double dx = (x - cx) / rx;
                    double dy = (y - cy) / ry;
                    double dz = (z - cz) / rz;
                    if (dx * dx + dy * dy + dz * dz <= 1.0) {
                        set(x, y, z, state);
                    }
                }
            }
        }
    }

    public void line(int x1, int y1, int z1, int x2, int y2, int z2, String state) {
        int steps = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(y2 - y1), Math.abs(z2 - z1)));
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            set((int) Math.round(x1 + (x2 - x1) * t), (int) Math.round(y1 + (y2 - y1) * t), (int) Math.round(z1 + (z2 - z1) * t), state);
        }
    }

    /** Extends a column downward from y until it meets existing blocks, at most maxDepth blocks. */
    public void foundation(int x, int y, int z, int maxDepth, String state) {
        for (int i = 0; i < maxDepth; i++) {
            String below = get(x, y - i, z).name();
            if (!below.equals("air") && !below.equals("water") && !below.endsWith("grass") && !below.endsWith("_leaves")) {
                return;
            }
            set(x, y - i, z, state);
        }
    }

    public void foundation(int x1, int y, int z1, int x2, int z2, int maxDepth, String state) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                foundation(x, y, z, maxDepth, state);
            }
        }
    }
}
