//? if fabric {
package com.weathered.fabric;

import com.weathered.common.WeatheredMod;
import com.weathered.common.command.WeatheredCommands;
import com.weathered.common.gameplay.WeatherGameplayHandler;
import com.weathered.common.network.EnderStormArcPayload;
import com.weathered.common.network.WeatherSyncPayload;
import com.weathered.common.weather.ServerWeatherManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class WeatheredFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(WeatherSyncPayload.TYPE, WeatherSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EnderStormArcPayload.TYPE, EnderStormArcPayload.STREAM_CODEC);

        WeatheredMod.init(new FabricPlatform());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                WeatheredCommands.register(dispatcher));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ServerWeatherManager.syncPlayer(handler.getPlayer()));

        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            ServerWeatherManager.tickLevel(level);
            WeatherGameplayHandler.tickLevel(level);
        });
    }
}
//? }
