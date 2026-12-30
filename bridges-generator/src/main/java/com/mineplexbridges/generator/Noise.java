package com.mineplexbridges.generator;

/** Seeded gradient-free value noise with smooth interpolation, returning values in -1..1. */
public final class Noise {

    private final long seed;

    public Noise(long seed) {
        this.seed = seed;
    }

    public static long mix(long value) {
        long h = value;
        h = (h ^ h >>> 30) * 0xbf58476d1ce4e5b9L;
        h = (h ^ h >>> 27) * 0x94d049bb133111ebL;
        return h ^ h >>> 31;
    }

    public double hash(int x, int y, int z) {
        long h = mix(seed + x * 0x9E3779B97F4A7C15L ^ mix(y * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L));
        return (h >>> 11) * 0x1.0p-53;
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    public double at(double x, double y, double z) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        int z0 = (int) Math.floor(z);
        double fx = fade(x - x0);
        double fy = fade(y - y0);
        double fz = fade(z - z0);
        double result = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1;
            int dy = i >> 1 & 1;
            int dz = i >> 2 & 1;
            double weight = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
            result += weight * hash(x0 + dx, y0 + dy, z0 + dz);
        }
        return result * 2 - 1;
    }

    public double fractal(double x, double z, int octaves) {
        double sum = 0;
        double amplitude = 1;
        double total = 0;
        for (int i = 0; i < octaves; i++) {
            sum += amplitude * at(x, i * 31.7, z);
            total += amplitude;
            x *= 2;
            z *= 2;
            amplitude *= 0.5;
        }
        return sum / total;
    }
}
