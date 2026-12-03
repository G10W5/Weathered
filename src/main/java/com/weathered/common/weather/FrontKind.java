package com.weathered.common.weather;

import java.util.Locale;

/**
 * Broad physical category of a drifting weather front before biome translation.
 */
public enum FrontKind {
    PRECIPITATION,
    SEVERE_FRONT,
    WIND_GALE,
    MIST_BANK,
    DIMENSIONAL_SPECIAL;

    public static FrontKind byName(String name) {
        if (name == null) {
            return PRECIPITATION;
        }
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return PRECIPITATION;
        }
    }
}
