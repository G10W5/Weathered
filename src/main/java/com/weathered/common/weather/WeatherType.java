package com.weathered.common.weather;

import java.util.Locale;

/**
 * All localized weather phenomena across the Overworld, Nether, and End.
 */
public enum WeatherType {
    CLEAR("clear", DimensionKind.ANY, "Clear", 0.0f, 0.72f, 0.80f, 0.90f, 0.0f, false, 0.0f, false),

    // Overworld
    DRIZZLE("drizzle", DimensionKind.OVERWORLD, "Drizzle / Sunshower", 0.25f, 0.68f, 0.75f, 0.84f, 0.16f, true, 0.15f, false),
    DOWNPOUR("downpour", DimensionKind.OVERWORLD, "Downpour / Monsoon", 0.75f, 0.36f, 0.42f, 0.50f, 0.60f, true, 0.45f, false),
    HAILSTORM("hailstorm", DimensionKind.OVERWORLD, "Hailstorm", 0.90f, 0.40f, 0.46f, 0.54f, 0.65f, true, 0.75f, true),
    SANDSTORM("sandstorm", DimensionKind.OVERWORLD, "Sandstorm", 0.85f, 0.76f, 0.58f, 0.36f, 0.88f, false, 0.95f, true),
    BLIZZARD("blizzard", DimensionKind.OVERWORLD, "Blizzard", 0.95f, 0.85f, 0.90f, 0.96f, 0.92f, true, 0.95f, true),
    GALE("gale", DimensionKind.OVERWORLD, "High Winds / Gale", 0.60f, 0.66f, 0.72f, 0.78f, 0.24f, false, 1.35f, false),
    DENSE_FOG("dense_fog", DimensionKind.OVERWORLD, "Dense Fog / Mist", 0.45f, 0.64f, 0.68f, 0.70f, 0.86f, false, 0.05f, false),

    // Nether
    ASHFALL("ashfall", DimensionKind.NETHER, "Ashfall", 0.50f, 0.24f, 0.20f, 0.20f, 0.58f, false, 0.25f, false),
    PYROCLASTIC_SQUALL("pyroclastic_squall", DimensionKind.NETHER, "Pyroclastic Squall", 0.95f, 0.46f, 0.16f, 0.08f, 0.76f, false, 1.05f, true),
    SOUL_GALE("soul_gale", DimensionKind.NETHER, "Soul Gale", 0.80f, 0.14f, 0.48f, 0.54f, 0.62f, false, 1.15f, true),
    BRIMSTONE_HAZE("brimstone_haze", DimensionKind.NETHER, "Brimstone Haze", 0.55f, 0.42f, 0.38f, 0.16f, 0.80f, false, 0.15f, false),

    // End
    ABYSSAL_UPWELLING("abyssal_upwelling", DimensionKind.END, "Abyssal Upwelling", 0.75f, 0.08f, 0.42f, 0.48f, 0.66f, false, 0.20f, false),
    VOID_UPDRAFT("void_updraft", DimensionKind.END, "Void Updrafts", 0.65f, 0.22f, 0.12f, 0.34f, 0.48f, false, 0.35f, false),
    ENDER_STORM("ender_storm", DimensionKind.END, "Ender Storm", 1.00f, 0.20f, 0.08f, 0.32f, 0.72f, false, 0.85f, true),
    COSMIC_AURORA("cosmic_aurora", DimensionKind.END, "Cosmic Aurora", 0.40f, 0.14f, 0.32f, 0.42f, 0.22f, false, 0.15f, false);

    public enum DimensionKind {
        ANY, OVERWORLD, NETHER, END
    }

    private final String id;
    private final DimensionKind dimension;
    private final String displayName;
    private final float severity;
    private final float fogR;
    private final float fogG;
    private final float fogB;
    private final float fogDensity;
    private final boolean precipitation;
    private final float windBoost;
    private final boolean hazardous;

    WeatherType(
            String id,
            DimensionKind dimension,
            String displayName,
            float severity,
            float fogR,
            float fogG,
            float fogB,
            float fogDensity,
            boolean precipitation,
            float windBoost,
            boolean hazardous
    ) {
        this.id = id;
        this.dimension = dimension;
        this.displayName = displayName;
        this.severity = severity;
        this.fogR = fogR;
        this.fogG = fogG;
        this.fogB = fogB;
        this.fogDensity = fogDensity;
        this.precipitation = precipitation;
        this.windBoost = windBoost;
        this.hazardous = hazardous;
    }

    public String id() {
        return id;
    }

    public DimensionKind dimension() {
        return dimension;
    }

    public String displayName() {
        return displayName;
    }

    public float severity() {
        return severity;
    }

    public float fogR() {
        return fogR;
    }

    public float fogG() {
        return fogG;
    }

    public float fogB() {
        return fogB;
    }

    public float fogDensity() {
        return fogDensity;
    }

    public boolean isPrecipitation() {
        return precipitation;
    }

    public float windBoost() {
        return windBoost;
    }

    public boolean isHazardous() {
        return hazardous;
    }

    public static WeatherType byId(String id) {
        if (id == null || id.isEmpty()) {
            return CLEAR;
        }
        String norm = id.toLowerCase(Locale.ROOT);
        for (WeatherType type : values()) {
            if (type.id.equals(norm)) {
                return type;
            }
        }
        return CLEAR;
    }
}
