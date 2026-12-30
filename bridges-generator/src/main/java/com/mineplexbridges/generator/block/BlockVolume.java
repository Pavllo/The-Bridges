package com.mineplexbridges.generator.block;

/** Sparse block storage split into 16³ sections. Writes outside the bounds are ignored. */
public final class BlockVolume {

    @FunctionalInterface
    public interface BlockVisitor {
        void visit(int x, int y, int z, int id);
    }

    private final StatePalette palette;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;
    private final int sx;
    private final int sy;
    private final int sz;
    private final int baseX;
    private final int baseY;
    private final int baseZ;
    private final short[][] sections;

    public BlockVolume(StatePalette palette, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (maxX < minX || maxY < minY || maxZ < minZ) {
            throw new IllegalArgumentException("Empty volume");
        }
        this.palette = palette;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
        this.baseX = minX >> 4;
        this.baseY = minY >> 4;
        this.baseZ = minZ >> 4;
        this.sx = (maxX >> 4) - baseX + 1;
        this.sy = (maxY >> 4) - baseY + 1;
        this.sz = (maxZ >> 4) - baseZ + 1;
        long count = (long) sx * sy * sz;
        if (count > 200_000) {
            throw new IllegalArgumentException("Volume too large");
        }
        this.sections = new short[(int) count][];
    }

    public StatePalette palette() {
        return palette;
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public int get(int x, int y, int z) {
        if (!contains(x, y, z)) {
            return 0;
        }
        short[] section = sections[sectionIndex(x, y, z)];
        return section == null ? 0 : section[cell(x, y, z)];
    }

    public BlockState state(int x, int y, int z) {
        return palette.state(get(x, y, z));
    }

    public void set(int x, int y, int z, int id) {
        if (!contains(x, y, z)) {
            return;
        }
        int index = sectionIndex(x, y, z);
        short[] section = sections[index];
        if (section == null) {
            if (id == 0) {
                return;
            }
            section = new short[4096];
            sections[index] = section;
        }
        section[cell(x, y, z)] = (short) id;
    }

    /** Raw section data for fast chunk generation, or null when the section is all air. Do not modify. */
    public short[] section(int sectionX, int sectionY, int sectionZ) {
        int x = sectionX - baseX;
        int y = sectionY - baseY;
        int z = sectionZ - baseZ;
        if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
            return null;
        }
        return sections[(y * sz + z) * sx + x];
    }

    private int sectionIndex(int x, int y, int z) {
        return (((y >> 4) - baseY) * sz + (z >> 4) - baseZ) * sx + (x >> 4) - baseX;
    }

    public static int cell(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    public void forEach(BlockVisitor visitor) {
        for (int index = 0; index < sections.length; index++) {
            short[] section = sections[index];
            if (section == null) {
                continue;
            }
            int bx = (index % sx + baseX) << 4;
            int bz = (index / sx % sz + baseZ) << 4;
            int by = (index / (sx * sz) + baseY) << 4;
            for (int cell = 0; cell < 4096; cell++) {
                if (section[cell] != 0) {
                    visitor.visit(bx | cell & 15, by | cell >> 8, bz | cell >> 4 & 15, section[cell]);
                }
            }
        }
    }

    public BlockVolume copy() {
        BlockVolume copy = new BlockVolume(palette, minX, minY, minZ, maxX, maxY, maxZ);
        for (int i = 0; i < sections.length; i++) {
            copy.sections[i] = sections[i] == null ? null : sections[i].clone();
        }
        return copy;
    }

    public long countBlocks() {
        long[] count = {0};
        forEach((x, y, z, id) -> count[0]++);
        return count[0];
    }

    public int minX() { return minX; }

    public int minY() { return minY; }

    public int minZ() { return minZ; }

    public int maxX() { return maxX; }

    public int maxY() { return maxY; }

    public int maxZ() { return maxZ; }

    public int width() { return maxX - minX + 1; }

    public int height() { return maxY - minY + 1; }

    public int length() { return maxZ - minZ + 1; }
}
