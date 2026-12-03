package com.weathered.common.weather;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * A localized drifting weather cell in 2D world space.
 */
public final class WeatherCell {
    public static final Codec<WeatherCell> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("id").forGetter(WeatherCell::id),
            Codec.DOUBLE.fieldOf("x").forGetter(WeatherCell::x),
            Codec.DOUBLE.fieldOf("z").forGetter(WeatherCell::z),
            Codec.DOUBLE.fieldOf("vx").forGetter(WeatherCell::vx),
            Codec.DOUBLE.fieldOf("vz").forGetter(WeatherCell::vz),
            Codec.DOUBLE.fieldOf("radius").forGetter(WeatherCell::radius),
            Codec.FLOAT.fieldOf("peak_intensity").forGetter(WeatherCell::peakIntensity),
            Codec.FLOAT.fieldOf("moisture").forGetter(WeatherCell::moisture),
            Codec.FLOAT.fieldOf("temp_offset").forGetter(WeatherCell::temperatureOffset),
            Codec.FLOAT.fieldOf("pressure_drop").forGetter(WeatherCell::pressureDrop),
            Codec.INT.fieldOf("age").forGetter(WeatherCell::ageTicks),
            Codec.INT.fieldOf("lifetime").forGetter(WeatherCell::lifetimeTicks),
            Codec.STRING.fieldOf("kind").forGetter(c -> c.kind.name()),
            Codec.STRING.optionalFieldOf("override").forGetter(c -> Optional.ofNullable(c.explicitOverride).map(WeatherType::id))
    ).apply(instance, (id, x, z, vx, vz, radius, peak, moisture, tempOffset, pressureDrop, age, lifetime, kindStr, overrideOpt) ->
            new WeatherCell(
                    id, x, z, vx, vz, radius, peak, moisture, tempOffset, pressureDrop,
                    age, lifetime, FrontKind.byName(kindStr),
                    overrideOpt.map(WeatherType::byId).filter(t -> t != WeatherType.CLEAR).orElse(null)
            )));

    public static final StreamCodec<FriendlyByteBuf, WeatherCell> STREAM_CODEC = StreamCodec.of(
            WeatherCell::encode,
            WeatherCell::decode
    );

    private final int id;
    private double x;
    private double z;
    private double prevX;
    private double prevZ;
    private double vx;
    private double vz;
    private final double radius;
    private final float peakIntensity;
    private final float moisture;
    private final float temperatureOffset;
    private final float pressureDrop;
    private int ageTicks;
    private final int lifetimeTicks;
    private final FrontKind kind;
    @Nullable
    private final WeatherType explicitOverride;

    public WeatherCell(
            int id,
            double x,
            double z,
            double vx,
            double vz,
            double radius,
            float peakIntensity,
            float moisture,
            float temperatureOffset,
            float pressureDrop,
            int ageTicks,
            int lifetimeTicks,
            FrontKind kind,
            @Nullable WeatherType explicitOverride
    ) {
        this.id = id;
        this.x = x;
        this.z = z;
        this.prevX = x;
        this.prevZ = z;
        this.vx = vx;
        this.vz = vz;
        this.radius = Math.max(48.0, radius);
        this.peakIntensity = clamp01(peakIntensity);
        this.moisture = clamp01(moisture);
        this.temperatureOffset = temperatureOffset;
        this.pressureDrop = Math.max(0.0f, pressureDrop);
        this.ageTicks = Math.max(0, ageTicks);
        this.lifetimeTicks = Math.max(200, lifetimeTicks);
        this.kind = kind != null ? kind : FrontKind.PRECIPITATION;
        this.explicitOverride = explicitOverride;
    }

    private static void encode(FriendlyByteBuf buf, WeatherCell cell) {
        buf.writeVarInt(cell.id);
        buf.writeDouble(cell.x);
        buf.writeDouble(cell.z);
        buf.writeDouble(cell.vx);
        buf.writeDouble(cell.vz);
        buf.writeDouble(cell.radius);
        buf.writeFloat(cell.peakIntensity);
        buf.writeFloat(cell.moisture);
        buf.writeFloat(cell.temperatureOffset);
        buf.writeFloat(cell.pressureDrop);
        buf.writeVarInt(cell.ageTicks);
        buf.writeVarInt(cell.lifetimeTicks);
        buf.writeVarInt(cell.kind.ordinal());
        buf.writeBoolean(cell.explicitOverride != null);
        if (cell.explicitOverride != null) {
            buf.writeVarInt(cell.explicitOverride.ordinal());
        }
    }

    private static WeatherCell decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        double x = buf.readDouble();
        double z = buf.readDouble();
        double vx = buf.readDouble();
        double vz = buf.readDouble();
        double radius = buf.readDouble();
        float peak = buf.readFloat();
        float moisture = buf.readFloat();
        float tempOffset = buf.readFloat();
        float pressureDrop = buf.readFloat();
        int age = buf.readVarInt();
        int lifetime = buf.readVarInt();
        int kindOrd = buf.readVarInt();
        FrontKind[] kinds = FrontKind.values();
        FrontKind kind = kindOrd >= 0 && kindOrd < kinds.length ? kinds[kindOrd] : FrontKind.PRECIPITATION;
        WeatherType override = null;
        if (buf.readBoolean()) {
            int typeOrd = buf.readVarInt();
            WeatherType[] types = WeatherType.values();
            if (typeOrd >= 0 && typeOrd < types.length) {
                override = types[typeOrd];
            }
        }
        return new WeatherCell(id, x, z, vx, vz, radius, peak, moisture, tempOffset, pressureDrop, age, lifetime, kind, override);
    }

    public void tick() {
        this.prevX = this.x;
        this.prevZ = this.z;
        this.x += this.vx;
        this.z += this.vz;
        this.ageTicks++;
    }

    public void setPrevPosition(double prevX, double prevZ) {
        this.prevX = prevX;
        this.prevZ = prevZ;
    }

    public boolean isExpired() {
        return ageTicks >= lifetimeTicks;
    }

    /**
     * Smooth lifecycle envelope (ramping in over first 15% and fading out over last 20%).
     */
    public float currentStrength() {
        if (ageTicks >= lifetimeTicks) {
            return 0.0f;
        }
        float progress = (float) ageTicks / (float) lifetimeTicks;
        float envelope;
        if (progress < 0.15f) {
            envelope = smoothstep(0.0f, 0.15f, progress);
        } else if (progress > 0.80f) {
            envelope = 1.0f - smoothstep(0.80f, 1.0f, progress);
        } else {
            envelope = 1.0f;
        }
        return peakIntensity * envelope;
    }

    /**
     * Intensity contribution at a world-space point (qx, qz).
     */
    public float sampleAt(double qx, double qz) {
        return sampleAtPosition(qx, qz, this.x, this.z);
    }

    public float sampleInterpolated(double qx, double qz, float partialTick) {
        double ix = this.prevX + (this.x - this.prevX) * partialTick;
        double iz = this.prevZ + (this.z - this.prevZ) * partialTick;
        return sampleAtPosition(qx, qz, ix, iz);
    }

    private float sampleAtPosition(double qx, double qz, double cx, double cz) {
        double dx = qx - cx;
        double dz = qz - cz;
        double distSq = dx * dx + dz * dz;
        if (distSq >= radius * radius) {
            return 0.0f;
        }
        double dist = Math.sqrt(distSq);
        float radial = 1.0f - smoothstep(0.20f, 1.0f, (float) (dist / radius));
        return currentStrength() * radial;
    }

    public WeatherCell copyInterpolated(float partialTick) {
        double ix = this.prevX + (this.x - this.prevX) * partialTick;
        double iz = this.prevZ + (this.z - this.prevZ) * partialTick;
        return new WeatherCell(id, ix, iz, vx, vz, radius, peakIntensity, moisture, temperatureOffset, pressureDrop, ageTicks, lifetimeTicks, kind, explicitOverride);
    }

    public WeatherCell copyAtFutureTicks(int ticksAhead) {
        return new WeatherCell(
                id,
                x + vx * ticksAhead,
                z + vz * ticksAhead,
                vx,
                vz,
                radius,
                peakIntensity,
                moisture,
                temperatureOffset,
                pressureDrop,
                ageTicks + ticksAhead,
                lifetimeTicks,
                kind,
                explicitOverride
        );
    }

    public int id() { return id; }
    public double x() { return x; }
    public double z() { return z; }
    public double prevX() { return prevX; }
    public double prevZ() { return prevZ; }
    public double vx() { return vx; }
    public double vz() { return vz; }
    public double radius() { return radius; }
    public float peakIntensity() { return peakIntensity; }
    public float moisture() { return moisture; }
    public float temperatureOffset() { return temperatureOffset; }
    public float pressureDrop() { return pressureDrop; }
    public int ageTicks() { return ageTicks; }
    public int lifetimeTicks() { return lifetimeTicks; }
    public FrontKind kind() { return kind; }
    @Nullable
    public WeatherType explicitOverride() { return explicitOverride; }

    public double interpolatedX(float partialTick) {
        return prevX + (x - prevX) * partialTick;
    }

    public double interpolatedZ(float partialTick) {
        return prevZ + (z - prevZ) * partialTick;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
