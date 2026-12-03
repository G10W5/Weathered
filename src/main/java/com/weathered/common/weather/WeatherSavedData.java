package com.weathered.common.weather;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-dimension saved localized weather cells and wind seed.
 */
public final class WeatherSavedData extends SavedData {
    public static final Codec<WeatherSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("wind_seed").forGetter(WeatherSavedData::windSeed),
            Codec.INT.fieldOf("next_cell_id").forGetter(WeatherSavedData::nextCellId),
            WeatherCell.CODEC.listOf().fieldOf("cells").forGetter(WeatherSavedData::cells)
    ).apply(instance, WeatherSavedData::new));

    public static final SavedDataType<WeatherSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("weathered", "weather_state"),
            WeatherSavedData::new,
            CODEC,
            DataFixTypes.LEVEL
    );

    private long windSeed;
    private int nextCellId;
    private final List<WeatherCell> cells;

    public WeatherSavedData() {
        this(0x57454154484552L, 1, List.of());
    }

    public WeatherSavedData(long windSeed, int nextCellId, List<WeatherCell> cells) {
        this.windSeed = windSeed;
        this.nextCellId = Math.max(1, nextCellId);
        this.cells = new ArrayList<>(cells);
    }

    public static WeatherSavedData get(ServerLevel level) {
        WeatherSavedData data = level.getDataStorage().computeIfAbsent(TYPE);
        if (data.windSeed == 0x57454154484552L) {
            data.windSeed = level.getSeed() ^ 0x57454154484552L;
            data.setDirty();
        }
        return data;
    }

    public long windSeed() {
        return windSeed;
    }

    public int nextCellId() {
        return nextCellId;
    }

    public int allocateCellId() {
        setDirty();
        return nextCellId++;
    }

    public List<WeatherCell> cells() {
        return cells;
    }
}
