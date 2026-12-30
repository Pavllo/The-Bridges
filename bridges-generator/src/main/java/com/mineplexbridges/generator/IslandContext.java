package com.mineplexbridges.generator;

import com.mineplexbridges.generator.arch.StructureGenerator;
import com.mineplexbridges.generator.arch.Style;
import com.mineplexbridges.generator.block.Canvas;

import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Consumer;

/** What a map's architect works with: an island-centred canvas, the terrain and the named building slots. */
public final class IslandContext {

    private final Canvas canvas;
    private final HeightField field;
    private final StructureGenerator arch;
    private final SplittableRandom random;
    private final ArenaSize size;
    private final int radius;
    private final int referenceRadius;
    private final boolean center;
    private final List<LootSpot> loot;

    /** A chest position in world coordinates. */
    public record LootSpot(int x, int y, int z, String tier) { }

    IslandContext(Canvas canvas, HeightField field, StructureGenerator arch, SplittableRandom random, ArenaSize size,
                  int radius, int referenceRadius, boolean center, List<LootSpot> loot) {
        this.canvas = canvas;
        this.field = field;
        this.arch = arch;
        this.random = random;
        this.size = size;
        this.radius = radius;
        this.referenceRadius = referenceRadius;
        this.center = center;
        this.loot = loot;
    }

    public Canvas canvas() { return canvas; }

    public HeightField field() { return field; }

    public StructureGenerator arch() { return arch; }

    public Style style() { return arch.style(); }

    public SplittableRandom random() { return random; }

    public ArenaSize size() { return size; }

    public int radius() { return radius; }

    public boolean large() { return size.ordinal() >= ArenaSize.MEDIUM.ordinal(); }

    /** Scales a dimension designed for the CLASSIC size, never below the minimum. */
    public int scale(int classicValue, int minimum) {
        return Math.max(minimum, (int) Math.round(classicValue * radius / (double) referenceRadius));
    }

    public int ground(int x, int z) {
        return field.height(x, z);
    }

    /** Direction from the island's middle to its first bridge gate. */
    int slotDirectionX() {
        return -field.pad(center ? "CORE" : "GATE0").x();
    }

    int slotDirectionZ() {
        return -field.pad(center ? "CORE" : "GATE0").z();
    }

    public HeightField.Pad slot(String name) {
        return field.pad(name);
    }

    /** Canvas on the slot's surface, turned so that local north faces the island's middle. */
    public Canvas on(String slot) {
        HeightField.Pad pad = field.pad(slot);
        return canvas.at(pad.x(), pad.y(), pad.z()).rotate(facingTurns(-pad.x(), -pad.z()));
    }

    /** Canvas on the slot's surface, turned so that local north points away from the island. */
    public Canvas outward(String slot) {
        return on(slot).rotate(2);
    }

    static int facingTurns(int dx, int dz) {
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx > 0 ? 1 : 3;
        }
        return dz > 0 ? 2 : 0;
    }

    /** Canvas on the terrain at the given island coordinates. */
    public Canvas onGround(int x, int z) {
        return canvas.at(x, field.height(x, z), z);
    }

    /** Runs the drawing once per quarter turn, for structures that must be fair to every team. */
    public void fourfold(Consumer<Canvas> drawing) {
        for (int i = 0; i < 4; i++) {
            drawing.accept(canvas.rotate(i));
        }
    }

    /** Places up to count objects on free land, keeping them apart from slots, paths and each other. */
    public int scatter(int count, int clearance, double maxDistance, Consumer<Canvas> drawing) {
        int placed = 0;
        for (int attempt = 0; attempt < count * 40 && placed < count; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = Math.sqrt(random.nextDouble()) * maxDistance * radius;
            int x = (int) Math.round(Math.cos(angle) * distance);
            int z = (int) Math.round(Math.sin(angle) * distance);
            if (!free(x, z, clearance)) {
                continue;
            }
            field.reserve(x, z, clearance);
            if (center) {
                for (int i = 0; i < 4; i++) {
                    drawing.accept(canvas.rotate(i).at(x, field.height(x, z), z));
                    int nx = -z;
                    z = x;
                    x = nx;
                    field.reserve(x, z, clearance);
                }
            } else {
                drawing.accept(canvas.at(x, field.height(x, z), z).rotate(random.nextInt(4)));
            }
            placed++;
        }
        return placed;
    }

    public boolean free(int x, int z, int clearance) {
        int y = field.height(x, z);
        for (int dx = -clearance; dx <= clearance; dx += Math.max(1, clearance / 2)) {
            for (int dz = -clearance; dz <= clearance; dz += Math.max(1, clearance / 2)) {
                if (!field.isLand(x + dx, z + dz) || field.isReserved(x + dx, z + dz) || Math.abs(field.height(x + dx, z + dz) - y) > 3) {
                    return false;
                }
            }
        }
        return canvas.isAir(x, y + 1, z) && !canvas.isAir(x, y, z);
    }

    /** Places a loot chest facing local north. Tiers match the loot tables: common, uncommon, rare, epic, legendary. */
    public void chest(Canvas c, int x, int y, int z, String tier) {
        c.set(x, y, z, "chest[facing=north]");
        c.clear(x, y + 1, z, x, y + 1, z);
        loot.add(new LootSpot(c.worldX(x, z), c.worldY(y), c.worldZ(x, z), tier));
    }
}
