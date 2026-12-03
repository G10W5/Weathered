//? if neoforge {
/*package com.weathered.neoforge;

import com.weathered.common.WeatheredMod;
import com.weathered.common.command.WeatheredCommands;
import com.weathered.common.gameplay.WeatherGameplayHandler;
import com.weathered.common.network.EnderStormArcPayload;
import com.weathered.common.network.WeatherSyncPayload;
import com.weathered.common.weather.ServerWeatherManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@Mod(WeatheredMod.MOD_ID)
public final class WeatheredNeoForge {
    public WeatheredNeoForge(IEventBus modBus) {
        WeatheredMod.init(new NeoForgePlatform(modBus));
        modBus.addListener(this::onRegisterPayloads);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::onLevelTick);
    }

    private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(
                WeatherSyncPayload.TYPE,
                WeatherSyncPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.weathered.client.ClientWeatherState.handleSync(payload))
        );
        registrar.playToClient(
                EnderStormArcPayload.TYPE,
                EnderStormArcPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.weathered.client.ClientWeatherState.handleEnderArc(payload))
        );
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        WeatheredCommands.register(event.getDispatcher());
    }

    private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            ServerWeatherManager.syncPlayer(serverPlayer);
        }
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            ServerWeatherManager.tickLevel(serverLevel);
            WeatherGameplayHandler.tickLevel(serverLevel);
        }
    }
}
*///? }
