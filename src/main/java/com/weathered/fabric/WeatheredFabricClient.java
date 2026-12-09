//? if fabric {
package com.weathered.fabric;

import com.weathered.client.ClientVersionCompat;
import com.weathered.client.ClientWeatherState;
import com.weathered.client.audio.WeatherAudioController;
import com.weathered.client.gui.WeatheredConfigScreen;
import com.weathered.client.particle.WeatherParticleSpawner;
import com.weathered.client.render.WeatherVaneRenderer;
import com.weathered.client.render.WindChimesRenderer;
import com.weathered.common.network.EnderStormArcPayload;
import com.weathered.common.network.WeatherSyncPayload;
import com.weathered.common.registry.WeatheredBlockEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

public final class WeatheredFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientWeatherState.init();

        ClientPlayNetworking.registerGlobalReceiver(WeatherSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientWeatherState.handleSync(payload)));
        ClientPlayNetworking.registerGlobalReceiver(EnderStormArcPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientWeatherState.handleEnderArc(payload)));

        ClientVersionCompat.registerBlockEntityRenderer(WeatheredBlockEntities.WEATHER_VANE.get(), WeatherVaneRenderer::new);
        ClientVersionCompat.registerBlockEntityRenderer(WeatheredBlockEntities.WIND_CHIMES.get(), WindChimesRenderer::new);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ClientWeatherState.clientTick(mc);
            WeatherParticleSpawner.clientTick(mc);
            WeatherAudioController.clientTick(mc);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("weathered-config")
                        .executes(ctx -> {
                            Minecraft mc = Minecraft.getInstance();
                            mc.execute(() -> mc.setScreenAndShow(new WeatheredConfigScreen(null)));
                            return 1;
                        })));
    }
}
//? }
