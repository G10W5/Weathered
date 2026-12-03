package com.weathered.common.weather;

/**
 * Deterministic 2D Simplex/Gradient noise for smooth wind fields, pressure fields, and cloud formations.
 */
public final class SimplexNoise2D {
    private static final double F2 = 0.5 * (Math.sqrt(3.0) - 1.0);
    private static final double G2 = (3.0 - Math.sqrt(3.0)) / 6.0;

    private static final int[][] GRAD2 = {
            {1, 1}, {-1, 1}, {1, -1}, {-1, -1},
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private SimplexNoise2D() {
    }

    public static double noise(long seed, double xin, double yin) {
        double s = (xin + yin) * F2;
        int i = fastFloor(xin + s);
        int j = fastFloor(yin + s);
        double t = (i + j) * G2;
        double x0 = xin - (i - t);
        double y0 = yin - (j - t);

        int i1 = x0 > y0 ? 1 : 0;
        int j1 = x0 > y0 ? 0 : 1;

        double x1 = x0 - i1 + G2;
        double y1 = y0 - j1 + G2;
        double x2 = x0 - 1.0 + 2.0 * G2;
        double y2 = y0 - 1.0 + 2.0 * G2;

        double n0 = cornerContribution(seed, i, j, x0, y0);
        double n1 = cornerContribution(seed, i + i1, j + j1, x1, y1);
        double n2 = cornerContribution(seed, i + 1, j + 1, x2, y2);

        return Math.max(-1.0, Math.min(1.0, 70.0 * (n0 + n1 + n2)));
    }

    public static double fbm(long seed, double x, double y, int octaves) {
        double sum = 0.0;
        double amp = 1.0;
        double freq = 1.0;
        double norm = 0.0;
        for (int o = 0; o < octaves; o++) {
            sum += amp * noise(seed + o * 1013L, x * freq, y * freq);
            norm += amp;
            amp *= 0.5;
            freq *= 2.02;
        }
        return norm > 0.0 ? sum / norm : 0.0;
    }

    private static double cornerContribution(long seed, int ix, int iy, double x, double y) {
        double t = 0.5 - x * x - y * y;
        if (t < 0.0) {
            return 0.0;
        }
        int h = hash(seed, ix, iy) & 7;
        t *= t;
        return t * t * (GRAD2[h][0] * x + GRAD2[h][1] * y);
    }

    private static int hash(long seed, int x, int y) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return (int) (h ^ (h >>> 31));
    }

    private static int fastFloor(double x) {
        int xi = (int) x;
        return x < xi ? xi - 1 : xi;
    }
}
