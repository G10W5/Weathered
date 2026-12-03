//? if neoforge {
/*package com.weathered.neoforge;

import com.weathered.client.ClientWeatherState;
import com.weathered.client.audio.WeatherAudioController;
import com.weathered.client.gui.WeatheredConfigScreen;
import com.weathered.client.particle.WeatherParticleSpawner;
import com.weathered.client.render.WeatherVaneRenderer;
import com.weathered.client.render.WindChimesRenderer;
import com.weathered.common.WeatheredMod;
import com.weathered.common.registry.WeatheredBlockEntities;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = WeatheredMod.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = WeatheredMod.MOD_ID, value = Dist.CLIENT)
public final class WeatheredNeoForgeClient {
    public WeatheredNeoForgeClient(ModContainer container, IEventBus modBus) {
        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parentScreen) -> new WeatheredConfigScreen(parentScreen)
        );
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ClientWeatherState.init();
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WeatheredBlockEntities.WEATHER_VANE.get(), WeatherVaneRenderer::new);
        event.registerBlockEntityRenderer(WeatheredBlockEntities.WIND_CHIMES.get(), WindChimesRenderer::new);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientWeatherState.clientTick(mc);
        WeatherParticleSpawner.clientTick(mc);
        WeatherAudioController.clientTick(mc);
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
                net.minecraft.commands.Commands.literal("weathered-config")
                        .executes(ctx -> {
                            Minecraft mc = Minecraft.getInstance();
                            mc.execute(() -> mc.setScreenAndShow(new WeatheredConfigScreen(null)));
                            return 1;
                        })
        );
    }
}
*///? }
