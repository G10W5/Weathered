package com.weathered.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Triggers a horizontal violet Ender Storm sky lightning arc on End clients.
 */
public record EnderStormArcPayload(
        double x1, double y1, double z1,
        double x2, double y2, double z2,
        float intensity,
        long seed
) implements CustomPacketPayload {

    public static final Type<EnderStormArcPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("weathered", "ender_storm_arc"));

    public static final StreamCodec<FriendlyByteBuf, EnderStormArcPayload> STREAM_CODEC = StreamCodec.of(
            EnderStormArcPayload::encode,
            EnderStormArcPayload::decode
    );

    private static void encode(FriendlyByteBuf buf, EnderStormArcPayload p) {
        buf.writeDouble(p.x1);
        buf.writeDouble(p.y1);
        buf.writeDouble(p.z1);
        buf.writeDouble(p.x2);
        buf.writeDouble(p.y2);
        buf.writeDouble(p.z2);
        buf.writeFloat(p.intensity);
        buf.writeLong(p.seed);
    }

    private static EnderStormArcPayload decode(FriendlyByteBuf buf) {
        return new EnderStormArcPayload(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readLong()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
