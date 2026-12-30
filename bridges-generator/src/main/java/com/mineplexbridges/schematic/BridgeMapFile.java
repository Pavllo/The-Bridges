package com.mineplexbridges.schematic;

import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.BridgePlan;
import com.mineplexbridges.generator.MapMetadata;
import com.mineplexbridges.generator.block.BlockRegistry;
import com.mineplexbridges.generator.block.BlockState;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The plugin's own structure format (.bmap): metadata, sparse block sections and ordered bridge slices in one
 * gzip stream. See docs/MAP_GENERATOR.md for the layout.
 */
public final class BridgeMapFile {

    private static final int MAGIC = 0x424D4150;
    private static final int VERSION = 1;
    private static final int MAX_STATES = Short.MAX_VALUE;

    private BridgeMapFile() {
    }

    public static void write(ArenaMap map, Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        BlockVolume volume = map.blocks();
        StatePalette palette = volume.palette();
        for (BridgePlan bridge : map.bridges()) {
            bridge.slices().forEach(slice -> slice.forEach(p -> palette.id(p.state())));
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary)), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            string(out, map.metadata().toYaml());
            out.writeInt(palette.size());
            for (int i = 0; i < palette.size(); i++) {
                string(out, palette.state(i).toString());
            }
            int[] bounds = {volume.minX(), volume.minY(), volume.minZ(), volume.maxX(), volume.maxY(), volume.maxZ()};
            for (int value : bounds) {
                out.writeInt(value);
            }
            for (int sy = bounds[1] >> 4; sy <= bounds[4] >> 4; sy++) {
                for (int sz = bounds[2] >> 4; sz <= bounds[5] >> 4; sz++) {
                    for (int sx = bounds[0] >> 4; sx <= bounds[3] >> 4; sx++) {
                        short[] section = volume.section(sx, sy, sz);
                        out.writeBoolean(section != null);
                        if (section != null) {
                            for (short value : section) {
                                out.writeShort(value);
                            }
                        }
                    }
                }
            }
            out.writeInt(map.bridges().size());
            for (BridgePlan bridge : map.bridges()) {
                string(out, bridge.id());
                out.writeInt(bridge.team());
                out.writeInt(bridge.width());
                point(out, bridge.start());
                point(out, bridge.end());
                out.writeInt(bridge.path().size());
                for (int[] p : bridge.path()) {
                    point(out, p);
                }
                out.writeInt(bridge.slices().size());
                for (List<BridgePlan.Placed> slice : bridge.slices()) {
                    out.writeInt(slice.size());
                    for (BridgePlan.Placed p : slice) {
                        out.writeInt(p.x());
                        out.writeInt(p.y());
                        out.writeInt(p.z());
                        out.writeShort(palette.id(p.state()));
                    }
                }
            }
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    public static ArenaMap read(Path file, BlockRegistry registry) throws IOException {
        long started = System.nanoTime();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)), 1 << 16))) {
            if (in.readInt() != MAGIC) {
                throw new IOException(file.getFileName() + " is not a bridges map");
            }
            int version = in.readInt();
            if (version != VERSION) {
                throw new IOException("Unsupported map file version " + version);
            }
            MapMetadata metadata = MapMetadata.fromYaml(string(in));
            int count = bounded(in.readInt(), MAX_STATES);
            StatePalette palette = new StatePalette(registry);
            short[] ids = new short[count];
            BlockState[] states = new BlockState[count];
            for (int i = 0; i < count; i++) {
                try {
                    ids[i] = (short) palette.id(string(in));
                } catch (IllegalArgumentException e) {
                    throw new IOException("Map uses an unknown block: " + e.getMessage(), e);
                }
                states[i] = palette.state(ids[i]);
            }
            int[] b = new int[6];
            for (int i = 0; i < 6; i++) {
                b[i] = in.readInt();
                if (Math.abs(b[i]) > 30_000_000) {
                    throw new IOException("Map bounds are out of range");
                }
            }
            BlockVolume volume = new BlockVolume(palette, b[0], b[1], b[2], b[3], b[4], b[5]);
            for (int sy = b[1] >> 4; sy <= b[4] >> 4; sy++) {
                for (int sz = b[2] >> 4; sz <= b[5] >> 4; sz++) {
                    for (int sx = b[0] >> 4; sx <= b[3] >> 4; sx++) {
                        if (!in.readBoolean()) {
                            continue;
                        }
                        for (int cell = 0; cell < 4096; cell++) {
                            int id = in.readShort();
                            if (id != 0) {
                                volume.set(sx << 4 | cell & 15, sy << 4 | cell >> 8, sz << 4 | cell >> 4 & 15, ids[bounded(id, count - 1)]);
                            }
                        }
                    }
                }
            }
            List<BridgePlan> bridges = new ArrayList<>();
            int bridgeCount = bounded(in.readInt(), 256);
            for (int i = 0; i < bridgeCount; i++) {
                String id = string(in);
                int team = in.readInt();
                int width = in.readInt();
                int[] start = point(in);
                int[] end = point(in);
                List<int[]> path = new ArrayList<>();
                int points = bounded(in.readInt(), 4096);
                for (int p = 0; p < points; p++) {
                    path.add(point(in));
                }
                List<List<BridgePlan.Placed>> slices = new ArrayList<>();
                int sliceCount = bounded(in.readInt(), 4096);
                for (int s = 0; s < sliceCount; s++) {
                    int size = bounded(in.readInt(), 65536);
                    List<BridgePlan.Placed> slice = new ArrayList<>(size);
                    for (int k = 0; k < size; k++) {
                        slice.add(new BridgePlan.Placed(in.readInt(), in.readInt(), in.readInt(), states[bounded(in.readShort(), count - 1)]));
                    }
                    slices.add(slice);
                }
                bridges.add(new BridgePlan(id, team, width, start, end, path, slices));
            }
            return new ArenaMap(metadata, volume, bridges, List.of(), (System.nanoTime() - started) / 1_000_000);
        }
    }

    private static int bounded(int value, int max) throws IOException {
        if (value < 0 || value > max) {
            throw new IOException("Corrupt map file: value " + value + " out of range");
        }
        return value;
    }

    private static void point(DataOutputStream out, int[] p) throws IOException {
        out.writeInt(p[0]);
        out.writeInt(p[1]);
        out.writeInt(p[2]);
    }

    private static int[] point(DataInputStream in) throws IOException {
        return new int[] {in.readInt(), in.readInt(), in.readInt()};
    }

    private static void string(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String string(DataInputStream in) throws IOException {
        byte[] bytes = new byte[bounded(in.readInt(), 1 << 22)];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
