package com.weathered.common.weather;

import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.network.EnderStormArcPayload;
import com.weathered.common.network.WeatherSyncPayload;
import com.weathered.common.platform.Services;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;

/**
 * Authoritative server-side localized weather simulation and client synchronization manager.
 */
public final class ServerWeatherManager {
    private static final int SYNC_INTERVAL_TICKS = 20;

    private ServerWeatherManager() {
    }

    public static void tickLevel(ServerLevel level) {
        WeatheredConfig config = WeatheredConfig.get();
        if (!config.enabled) {
            return;
        }

        WeatherSavedData data = WeatherSavedData.get(level);
        List<WeatherCell> cells = data.cells();
        boolean changed = false;

        Iterator<WeatherCell> it = cells.iterator();
        while (it.hasNext()) {
            WeatherCell cell = it.next();
            cell.tick();
            if (cell.isExpired()) {
                it.remove();
                changed = true;
            }
        }
        if (!cells.isEmpty()) {
            data.setDirty();
        }

        // Suppress vanilla global weather when Overworld localized weather is active
        if (config.overrideVanillaGlobalWeather && level.dimension() == Level.OVERWORLD) {
            if (level.isRaining() || level.isThundering()) {
                level.resetWeatherCycle();
            }
        }

        // Natural localized front spawning near active players
        List<ServerPlayer> players = level.players();
        if (!players.isEmpty() && isDimensionEnabled(level, config)) {
            long gameTime = level.getGameTime();
            int spawnCheckInterval = Math.max(80, (int) (320 / config.frontFrequency));
            if (gameTime % spawnCheckInterval == 0 && cells.size() < config.maxCellsPerDimension) {
                if (level.getRandom().nextFloat() < 0.48f * config.frontFrequency) {
                    spawnNaturalCellNearPlayers(level, data, players);
                    changed = true;
                }
            }

            // Emit horizontal violet sky arcs during active End Ender Storms
            if (level.dimension() == Level.END && gameTime % 18 == 0) {
                for (ServerPlayer player : players) {
                    WeatherSample sample = sampleAt(level, player.getX(), player.getY(), player.getZ());
                    if (sample.type() == WeatherType.ENDER_STORM && sample.intensity() > 0.20f
                            && level.getRandom().nextFloat() < 0.62f * sample.intensity()) {
                        emitEnderStormArc(level, player, sample.intensity());
                    }
                }
            }
        }

        if (changed || level.getGameTime() % SYNC_INTERVAL_TICKS == 0) {
            syncDimension(level, data);
        }
    }

    public static void syncPlayer(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        WeatherSavedData data = WeatherSavedData.get(level);
        Services.platform().sendToPlayer(player, new WeatherSyncPayload(
                level.dimension().identifier(),
                data.windSeed(),
                level.getGameTime(),
                List.copyOf(data.cells())
        ));
    }

    public static void syncDimension(ServerLevel level, WeatherSavedData data) {
        if (level.players().isEmpty()) {
            return;
        }
        Services.platform().sendToDimension(level, new WeatherSyncPayload(
                level.dimension().identifier(),
                data.windSeed(),
                level.getGameTime(),
                List.copyOf(data.cells())
        ));
    }

    public static WeatherSample sampleAt(ServerLevel level, double x, double y, double z) {
        WeatherSavedData data = WeatherSavedData.get(level);
        return WeatherEngine.sample(level, data.windSeed(), x, y, z, level.getGameTime(), data.cells());
    }

    public static WeatherCell spawnExplicitCell(
            ServerLevel level,
            double centerX,
            double centerZ,
            WeatherType type,
            float intensity,
            double radius
    ) {
        WeatherSavedData data = WeatherSavedData.get(level);
        // Replace overlapping explicit cells at the same location so switching weather via /weathered spawn is clean
        data.cells().removeIf(existing -> existing.explicitOverride() != null
                && Math.hypot(existing.x() - centerX, existing.z() - centerZ) < Math.max(180.0, radius * 0.65));

        WindField.WindVector wind = WindField.sample(data.windSeed(), centerX, centerZ, level.getGameTime(), data.cells());
        // Gentle realistic meteorological drift (~0.36 blocks/sec) so spawned fronts linger for 10+ minutes!
        double speed = 0.018;
        double vx = Math.cos(wind.angleRad()) * speed;
        double vz = Math.sin(wind.angleRad()) * speed;

        FrontKind kind = switch (type) {
            case HAILSTORM, BLIZZARD, SANDSTORM, PYROCLASTIC_SQUALL, ENDER_STORM -> FrontKind.SEVERE_FRONT;
            case GALE, SOUL_GALE, VOID_UPDRAFT -> FrontKind.WIND_GALE;
            case DENSE_FOG, BRIMSTONE_HAZE -> FrontKind.MIST_BANK;
            case ABYSSAL_UPWELLING, COSMIC_AURORA -> FrontKind.DIMENSIONAL_SPECIAL;
            default -> FrontKind.PRECIPITATION;
        };

        // 16,800 ticks (14 min) total lifetime, starting past initial ramp so client smoothly crossfades in & holds ~10+ min
        WeatherCell cell = new WeatherCell(
                data.allocateCellId(),
                centerX,
                centerZ,
                vx,
                vz,
                radius,
                intensity,
                type == WeatherType.SANDSTORM || type == WeatherType.GALE ? 0.25f : 0.85f,
                type == WeatherType.BLIZZARD || type == WeatherType.HAILSTORM ? -0.35f : 0.0f,
                8.0f + intensity * 18.0f,
                2520,
                16800,
                kind,
                type
        );
        data.cells().add(cell);
        data.setDirty();
        syncDimension(level, data);
        return cell;
    }

    public static int clearCells(ServerLevel level) {
        WeatherSavedData data = WeatherSavedData.get(level);
        int count = data.cells().size();
        data.cells().clear();
        data.setDirty();
        syncDimension(level, data);
        return count;
    }

    private static void spawnNaturalCellNearPlayers(ServerLevel level, WeatherSavedData data, List<ServerPlayer> players) {
        RandomSource random = level.getRandom();
        ServerPlayer anchor = players.get(random.nextInt(players.size()));
        WindField.WindVector wind = WindField.sample(data.windSeed(), anchor.getX(), anchor.getZ(), level.getGameTime(), data.cells());

        // Large, slow-moving regional weather systems that linger naturally for 5-10 real minutes
        double radius = 380.0 + random.nextDouble() * 260.0;
        double spawnDist = radius * 0.85 + 60.0 + random.nextDouble() * 100.0;
        double lateral = (random.nextDouble() - 0.5) * 180.0;
        double cos = Math.cos(wind.angleRad());
        double sin = Math.sin(wind.angleRad());
        double sx = anchor.getX() - cos * spawnDist - sin * lateral;
        double sz = anchor.getZ() - sin * spawnDist + cos * lateral;

        double driftSpeed = 0.042 + random.nextDouble() * 0.040;
        double vx = cos * driftSpeed;
        double vz = sin * driftSpeed;

        FrontKind kind = pickFrontKind(level, random);
        float peak = switch (kind) {
            case SEVERE_FRONT -> 0.72f + random.nextFloat() * 0.28f;
            case WIND_GALE -> 0.55f + random.nextFloat() * 0.35f;
            case MIST_BANK -> 0.50f + random.nextFloat() * 0.35f;
            case DIMENSIONAL_SPECIAL -> 0.55f + random.nextFloat() * 0.40f;
            default -> 0.48f + random.nextFloat() * 0.42f;
        };
        float moisture = kind == FrontKind.PRECIPITATION || kind == FrontKind.MIST_BANK
                ? 0.55f + random.nextFloat() * 0.45f
                : 0.25f + random.nextFloat() * 0.50f;
        float tempOffset = kind == FrontKind.SEVERE_FRONT ? (random.nextFloat() - 0.65f) * 0.45f : (random.nextFloat() - 0.5f) * 0.2f;
        float pressureDrop = (kind == FrontKind.SEVERE_FRONT ? 14.0f : 6.0f) + random.nextFloat() * 10.0f;
        int lifetime = 9600 + random.nextInt(7200); // 8-14 minutes

        WeatherCell cell = new WeatherCell(
                data.allocateCellId(),
                sx, sz, vx, vz, radius,
                peak, moisture, tempOffset, pressureDrop,
                0, lifetime, kind, null
        );
        data.cells().add(cell);
        data.setDirty();
    }

    private static FrontKind pickFrontKind(ServerLevel level, RandomSource random) {
        if (level.dimension() == Level.END) {
            float r = random.nextFloat();
            if (r < 0.35f) return FrontKind.DIMENSIONAL_SPECIAL;
            if (r < 0.60f) return FrontKind.MIST_BANK;
            if (r < 0.82f) return FrontKind.WIND_GALE;
            return FrontKind.SEVERE_FRONT;
        }
        if (level.dimension() == Level.NETHER) {
            float r = random.nextFloat();
            if (r < 0.40f) return FrontKind.PRECIPITATION;
            if (r < 0.65f) return FrontKind.MIST_BANK;
            if (r < 0.84f) return FrontKind.WIND_GALE;
            return FrontKind.SEVERE_FRONT;
        }
        float r = random.nextFloat();
        if (r < 0.42f) return FrontKind.PRECIPITATION;
        if (r < 0.64f) return FrontKind.SEVERE_FRONT;
        if (r < 0.82f) return FrontKind.WIND_GALE;
        return FrontKind.MIST_BANK;
    }

    private static void emitEnderStormArc(ServerLevel level, ServerPlayer player, float intensity) {
        RandomSource r = level.getRandom();
        double angle = r.nextDouble() * Math.PI * 2.0;
        double dist = 28.0 + r.nextDouble() * 75.0;
        double x1 = player.getX() + Math.cos(angle) * dist;
        double z1 = player.getZ() + Math.sin(angle) * dist;
        double y1 = player.getY() + 26.0 + r.nextDouble() * 34.0;
        double arcAngle = angle + (r.nextDouble() - 0.5) * 2.2;
        double arcLen = 40.0 + r.nextDouble() * 70.0;
        double x2 = x1 + Math.cos(arcAngle) * arcLen;
        double z2 = z1 + Math.sin(arcAngle) * arcLen;
        double y2 = y1 + (r.nextDouble() - 0.5) * 14.0;

        Services.platform().sendToDimension(level, new EnderStormArcPayload(
                x1, y1, z1, x2, y2, z2, intensity, r.nextLong()
        ));
    }

    private static boolean isDimensionEnabled(ServerLevel level, WeatheredConfig config) {
        if (level.dimension() == Level.NETHER) return config.enableNetherWeather;
        if (level.dimension() == Level.END) return config.enableEndWeather;
        return config.enableOverworldWeather;
    }

    @Nullable
    public static WeatherType parseWeatherArg(String raw) {
        WeatherType type = WeatherType.byId(raw);
        return type != WeatherType.CLEAR ? type : null;
    }
}
