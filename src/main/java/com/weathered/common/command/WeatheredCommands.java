package com.weathered.common.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.weathered.common.compat.WeatheredVersionCompat;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.platform.Services;
import com.weathered.common.weather.ServerWeatherManager;
import com.weathered.common.weather.WeatherCell;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherSavedData;
import com.weathered.common.weather.WeatherType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Registers the server-side {@code /weathered} command suite.
 */
public final class WeatheredCommands {
    private static final PermissionProviderCheck<CommandSourceStack> REQUIRE_GAMEMASTER =
            Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));

    private WeatheredCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> spawnCmd = Commands.literal("spawn")
                .requires(REQUIRE_GAMEMASTER);
        for (WeatherType weatherType : WeatherType.values()) {
            if (weatherType == WeatherType.CLEAR) {
                continue;
            }
            final String typeId = weatherType.id();
            spawnCmd.then(Commands.literal(typeId)
                    .executes(ctx -> spawn(ctx.getSource(), typeId, 0.85f, 480.0))
                    .then(Commands.argument("intensity", WeatheredVersionCompat.floatArg(0.1f, 1.0f))
                            .executes(ctx -> spawn(
                                    ctx.getSource(),
                                    typeId,
                                    FloatArgumentType.getFloat(ctx, "intensity"),
                                    480.0
                            ))
                            .then(Commands.argument("radius", WeatheredVersionCompat.doubleArg(64.0, 1600.0))
                                    .executes(ctx -> spawn(
                                            ctx.getSource(),
                                            typeId,
                                            FloatArgumentType.getFloat(ctx, "intensity"),
                                            DoubleArgumentType.getDouble(ctx, "radius")
                                    )))));
        }

        dispatcher.register(Commands.literal("weathered")
                .then(Commands.literal("status")
                        .executes(ctx -> status(ctx.getSource())))
                .then(spawnCmd)
                .then(Commands.literal("clear")
                        .requires(REQUIRE_GAMEMASTER)
                        .executes(ctx -> clear(ctx.getSource())))
                .then(Commands.literal("reload")
                        .requires(REQUIRE_GAMEMASTER)
                        .executes(ctx -> reload(ctx.getSource())))
        );
    }

    private static int status(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        Vec3 pos = source.getPosition();
        WeatherSample sample = ServerWeatherManager.sampleAt(level, pos.x, pos.y, pos.z);
        ShelterDetector.ShelterInfo shelter = ShelterDetector.inspect(level, BlockPos.containing(pos));
        WeatherSavedData data = WeatherSavedData.get(level);

        source.sendSuccess(() -> Component.literal("=== Weathered Status ===")
                .withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.ROOT,
                "Weather: %s (%.0f%%) | Active Cells: %d",
                sample.type().displayName(), sample.intensity() * 100.0f, data.cells().size()
        )).withStyle(ChatFormatting.WHITE), false);
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.ROOT,
                "Wind: %.2f %s | Pressure: %.1f hPa (%s, %+.2f/min)",
                sample.windSpeed(), sample.compassDirection(),
                sample.pressureHpa(), sample.pressureTrendLabel(), sample.pressureTrendHpaPerMin()
        )).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.ROOT,
                "Shelter Enclosure: %.0f%% | Sky Exposure: %.0f%%",
                shelter.enclosure() * 100.0f, shelter.skyExposure() * 100.0f
        )).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int spawn(CommandSourceStack source, String typeId, float intensity, double radius) {
        WeatherType type = ServerWeatherManager.parseWeatherArg(typeId);
        if (type == null) {
            source.sendFailure(Component.literal("Unknown weather type: " + typeId));
            return 0;
        }
        Vec3 pos = source.getPosition();
        WeatherCell cell = ServerWeatherManager.spawnExplicitCell(source.getLevel(), pos.x, pos.z, type, intensity, radius);
        source.sendSuccess(() -> Component.literal(String.format(
                Locale.ROOT,
                "Spawned %s front (ID #%d, intensity %.0f%%, radius %.0fm)",
                type.displayName(), cell.id(), intensity * 100.0f, radius
        )).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int clear(CommandSourceStack source) {
        int removed = ServerWeatherManager.clearCells(source.getLevel());
        source.sendSuccess(() -> Component.literal("Cleared " + removed + " localized weather front(s).")
                .withStyle(ChatFormatting.YELLOW), true);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        WeatheredConfig.load(Services.platform().getConfigDir());
        ServerLevel level = source.getLevel();
        ServerWeatherManager.syncDimension(level, WeatherSavedData.get(level));
        source.sendSuccess(() -> Component.literal("Reloaded weathered.json configuration.")
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }
}
