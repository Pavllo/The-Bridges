package com.mineplexbridges.generator;

import com.mineplexbridges.generator.block.BlockVolume;
import com.mineplexbridges.generator.block.StatePalette;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Offline map previews. These are renders of the block data, not in-game screenshots. */
public final class PreviewRenderer {

    private PreviewRenderer() {
    }

    private static int[] colors(StatePalette palette) {
        int[] colors = new int[palette.size()];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = palette.registry().block(palette.state(i).name()).color();
        }
        return colors;
    }

    private static int shade(int rgb, double factor) {
        int r = (int) Math.min(255, (rgb >> 16 & 255) * factor);
        int g = (int) Math.min(255, (rgb >> 8 & 255) * factor);
        int b = (int) Math.min(255, (rgb & 255) * factor);
        return r << 16 | g << 8 | b;
    }


    /** One pixel block per column, shaded by height difference like a vanilla map item. */
    public static BufferedImage topDown(BlockVolume volume, int hideAbove, int scale) {
        int[] colors = colors(volume.palette());
        BufferedImage image = new BufferedImage(volume.width() * scale, volume.length() * scale, BufferedImage.TYPE_INT_RGB);
        int[] previous = new int[volume.width()];
        for (int z = volume.minZ(); z <= volume.maxZ(); z++) {
            for (int x = volume.minX(); x <= volume.maxX(); x++) {
                int top = Integer.MIN_VALUE;
                int color = 0x10131c;
                for (int y = Math.min(volume.maxY(), hideAbove); y >= volume.minY(); y--) {
                    int id = volume.get(x, y, z);
                    if (id != 0) {
                        top = y;
                        color = colors[id];
                        break;
                    }
                }
                int column = x - volume.minX();
                double factor = 1;
                if (top != Integer.MIN_VALUE) {
                    factor = 0.75 + Math.min(0.45, Math.max(0, (top - 55) / 90.0));
                    factor *= top > previous[column] ? 1.14 : top < previous[column] ? 0.84 : 1;
                }
                previous[column] = top == Integer.MIN_VALUE ? 0 : top;
                int rgb = shade(color, factor);
                for (int px = 0; px < scale; px++) {
                    for (int py = 0; py < scale; py++) {
                        image.setRGB(column * scale + px, (z - volume.minZ()) * scale + py, rgb);
                    }
                }
            }
        }
        return image;
    }

    /** Dimetric view from the south-east, drawn back to front with three shaded faces per block. */
    public static BufferedImage isometric(BlockVolume volume, int hideAbove, int unit) {
        StatePalette palette = volume.palette();
        int[] colors = colors(palette);
        int width = (volume.width() + volume.length()) * unit + 2 * unit;
        int bottom = Integer.MAX_VALUE;
        int top = Integer.MIN_VALUE;
        for (int y = volume.minY(); y <= Math.min(volume.maxY(), hideAbove); y++) {
            boolean any = false;
            for (int x = volume.minX(); x <= volume.maxX() && !any; x += 1) {
                for (int z = volume.minZ(); z <= volume.maxZ(); z += 1) {
                    if (volume.get(x, y, z) != 0) {
                        any = true;
                        break;
                    }
                }
            }
            if (any) {
                bottom = Math.min(bottom, y);
                top = y;
            }
        }
        int height = (volume.width() + volume.length()) * unit / 2 + (top - bottom + 3) * unit;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x9cc4e8), 0, height, new Color(0x2a3550)));
        g.fillRect(0, 0, width, height);
        g.dispose();
        for (int z = volume.minZ(); z <= volume.maxZ(); z++) {
            for (int x = volume.minX(); x <= volume.maxX(); x++) {
                for (int y = bottom; y <= top; y++) {
                    int id = volume.get(x, y, z);
                    if (id == 0) {
                        continue;
                    }
                    boolean up = y < top && volume.get(x, y + 1, z) != 0;
                    boolean right = volume.get(x + 1, y, z) != 0;
                    boolean left = volume.get(x, y, z + 1) != 0;
                    if (up && right && left) {
                        continue;
                    }
                    int sx = (x - volume.minX() - (z - volume.minZ()) + volume.length()) * unit;
                    int sy = (x - volume.minX() + z - volume.minZ()) * unit / 2 + (top - y) * unit;
                    int color = colors[id];
                    fill(image, sx - unit, sy, 2 * unit, Math.max(1, unit), up ? shade(color, 0.7) : color);
                    fill(image, sx - unit, sy + Math.max(1, unit), unit, unit, shade(color, 0.78));
                    fill(image, sx, sy + Math.max(1, unit), unit, unit, shade(color, 0.6));
                }
            }
        }
        return image;
    }

    private static void fill(BufferedImage image, int x, int y, int w, int h, int rgb) {
        for (int px = Math.max(0, x); px < Math.min(image.getWidth(), x + w); px++) {
            for (int py = Math.max(0, y); py < Math.min(image.getHeight(), y + h); py++) {
                image.setRGB(px, py, rgb);
            }
        }
    }

    public static void label(BufferedImage image, String text) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        int w = g.getFontMetrics().stringWidth(text);
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(8, 8, w + 16, 26);
        g.setColor(Color.WHITE);
        g.drawString(text, 16, 26);
        g.dispose();
    }
}
