package com.mineplexbridges.generator.cli;

import com.mineplexbridges.generator.ArenaMap;
import com.mineplexbridges.generator.PreviewRenderer;
import com.mineplexbridges.generator.ValidationReport;
import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.schematic.BridgeMapFile;
import com.mineplexbridges.schematic.SpongeSchematic;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Writes one map in the requested formats, sorted into classic, modern, lobbies, previews and reports. */
public final class MapExporter {

    private MapExporter() {
    }

    public static void export(ArenaMap map, Path root, List<String> formats, String variant) throws IOException {
        String id = map.metadata().id;
        boolean lobby = map.metadata().category.equals("LOBBY");
        Path folder = lobby ? root.resolve("lobbies") : root.resolve("maps").resolve(map.metadata().category.toLowerCase(Locale.ROOT));
        Files.createDirectories(folder);
        if (formats.contains("yml")) {
            Files.writeString(folder.resolve(id + ".yml"), map.metadata().toYaml());
        }
        if (formats.contains("bmap")) {
            BridgeMapFile.write(map, folder.resolve(id + ".bmap"));
        }
        BlockVolume open = lobby ? map.blocks() : map.withBridges();
        if (formats.contains("schem")) {
            if (lobby) {
                SpongeSchematic.write(map.blocks(), folder.resolve(id + ".schem"));
            } else {
                if (!variant.equals("WITH_BRIDGES")) {
                    SpongeSchematic.write(map.blocks(), folder.resolve(id + "_NO_BRIDGES.schem"));
                }
                if (!variant.equals("NO_BRIDGES")) {
                    SpongeSchematic.write(open, folder.resolve(id + "_WITH_BRIDGES.schem"));
                }
            }
        }
        if (formats.contains("preview")) {
            preview(map, open, root.resolve("previews"));
        }
        if (formats.contains("report")) {
            Path reports = root.resolve("validation-reports");
            Files.createDirectories(reports);
            Files.writeString(reports.resolve(id + ".md"), ValidationReport.of(map).toMarkdown());
        }
    }

    public static void preview(ArenaMap map, BlockVolume blocks, Path folder) throws IOException {
        Files.createDirectories(folder);
        String id = map.metadata().id;
        boolean lobby = map.metadata().category.equals("LOBBY");
        // The bastion is underground and the atrium is roofed, so their previews are cut open.
        int cut = id.equals("trial_bastion_lobby") ? 72 : id.equals("clockwork_atrium") ? 79 : lobby ? 145 : (int) map.metadata().waiting.y() - 5;
        BufferedImage iso = PreviewRenderer.isometric(blocks, cut, lobby ? 5 : 3);
        PreviewRenderer.label(iso, map.metadata().displayName + " (offline render, not a screenshot)");
        ImageIO.write(iso, "png", folder.resolve(id + "_isometric.png").toFile());
        BufferedImage top = PreviewRenderer.topDown(blocks, cut, lobby ? 5 : 2);
        PreviewRenderer.label(top, map.metadata().displayName + " (offline render, not a screenshot)");
        ImageIO.write(top, "png", folder.resolve(id + "_top.png").toFile());
    }
}
