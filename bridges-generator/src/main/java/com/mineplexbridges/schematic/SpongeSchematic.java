package com.mineplexbridges.schematic;

import com.mineplexbridges.generator.block.BlockVolume;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Writes Sponge schematic version 2 files, readable by WorldEdit and FastAsyncWorldEdit. */
public final class SpongeSchematic {

    /** Data version of Minecraft 1.21.11, the version the block palette was taken from. */
    public static final int DATA_VERSION = 4671;

    private SpongeSchematic() {
    }

    /** The paste origin is the arena centre at y = 64. */
    public static void write(BlockVolume volume, Path file) throws IOException {
        int[] box = trim(volume);
        int width = box[3] - box[0] + 1;
        int height = box[4] - box[1] + 1;
        int length = box[5] - box[2] + 1;
        Map<Integer, Integer> palette = new LinkedHashMap<>();
        ByteArrayOutputStream data = new ByteArrayOutputStream(width * height * length);
        for (int y = box[1]; y <= box[4]; y++) {
            for (int z = box[2]; z <= box[5]; z++) {
                for (int x = box[0]; x <= box[3]; x++) {
                    int id = palette.computeIfAbsent(volume.get(x, y, z), k -> palette.size());
                    while ((id & ~0x7F) != 0) {
                        data.write(id & 0x7F | 0x80);
                        id >>>= 7;
                    }
                    data.write(id);
                }
            }
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (OutputStream raw = Files.newOutputStream(file); DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(raw)))) {
            header(out, 10, "Schematic");
            intTag(out, "Version", 2);
            intTag(out, "DataVersion", DATA_VERSION);
            header(out, 2, "Width");
            out.writeShort(width);
            header(out, 2, "Height");
            out.writeShort(height);
            header(out, 2, "Length");
            out.writeShort(length);
            header(out, 11, "Offset");
            out.writeInt(3);
            out.writeInt(0);
            out.writeInt(0);
            out.writeInt(0);
            header(out, 10, "Metadata");
            intTag(out, "WEOffsetX", box[0]);
            intTag(out, "WEOffsetY", box[1] - 64);
            intTag(out, "WEOffsetZ", box[2]);
            out.writeByte(0);
            intTag(out, "PaletteMax", palette.size());
            header(out, 10, "Palette");
            for (Map.Entry<Integer, Integer> entry : palette.entrySet()) {
                intTag(out, "minecraft:" + volume.palette().state(entry.getKey()), entry.getValue());
            }
            out.writeByte(0);
            header(out, 7, "BlockData");
            out.writeInt(data.size());
            data.writeTo(out);
            header(out, 9, "BlockEntities");
            out.writeByte(10);
            out.writeInt(0);
            out.writeByte(0);
        }
    }

    /** Smallest box holding every block. */
    public static int[] trim(BlockVolume volume) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        volume.forEach((x, y, z, id) -> {
            box[0] = Math.min(box[0], x);
            box[1] = Math.min(box[1], y);
            box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x);
            box[4] = Math.max(box[4], y);
            box[5] = Math.max(box[5], z);
        });
        if (box[0] > box[3]) {
            throw new IllegalArgumentException("Volume has no blocks");
        }
        return box;
    }

    private static void header(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        byte[] bytes = name.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static void intTag(DataOutputStream out, String name, int value) throws IOException {
        header(out, 3, name);
        out.writeInt(value);
    }
}
