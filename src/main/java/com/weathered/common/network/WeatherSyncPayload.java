package com.weathered.common.network;

import com.weathered.common.weather.WeatherCell;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Syncs localized weather cells and wind seed for a dimension from server to client.
 */
public record WeatherSyncPayload(
        Identifier dimensionId,
        long windSeed,
        long gameTime,
        List<WeatherCell> cells
) implements CustomPacketPayload {

    public static final Type<WeatherSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("weathered", "weather_sync"));

    public static final StreamCodec<FriendlyByteBuf, WeatherSyncPayload> STREAM_CODEC = StreamCodec.of(
            WeatherSyncPayload::encode,
            WeatherSyncPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, WeatherSyncPayload payload) {
        buf.writeIdentifier(payload.dimensionId);
        buf.writeLong(payload.windSeed);
        buf.writeLong(payload.gameTime);
        buf.writeVarInt(payload.cells.size());
        for (WeatherCell cell : payload.cells) {
            WeatherCell.STREAM_CODEC.encode(buf, cell);
        }
    }

    private static WeatherSyncPayload decode(FriendlyByteBuf buf) {
        Identifier dim = buf.readIdentifier();
        long seed = buf.readLong();
        long gameTime = buf.readLong();
        int count = Math.min(64, Math.max(0, buf.readVarInt()));
        List<WeatherCell> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            cells.add(WeatherCell.STREAM_CODEC.decode(buf));
        }
        return new WeatherSyncPayload(dim, seed, gameTime, cells);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
