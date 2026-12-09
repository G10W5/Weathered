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
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.lang.reflect.Method;

@Mod(value = WeatheredMod.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = WeatheredMod.MOD_ID, value = Dist.CLIENT)
public final class WeatheredNeoForgeClient {
    @SuppressWarnings({"unchecked", "rawtypes"})
    public WeatheredNeoForgeClient(ModContainer container, IEventBus modBus) {
        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parentScreen) -> new WeatheredConfigScreen(parentScreen)
        );
        try {
            Class<? extends Event> legacyEventCls = (Class<? extends Event>) Class.forName(
                    "net.neoforged.neoforge.client.event.EntityRenderersEvent$RegisterRenderers");
            modBus.addListener(legacyEventCls, event -> {
                try {
                    Method reg = legacyEventCls.getMethod("registerBlockEntityRenderer", BlockEntityType.class, BlockEntityRendererProvider.class);
                    reg.invoke(event, WeatheredBlockEntities.WEATHER_VANE.get(), (BlockEntityRendererProvider) WeatherVaneRenderer::new);
                    reg.invoke(event, WeatheredBlockEntities.WIND_CHIMES.get(), (BlockEntityRendererProvider) WindChimesRenderer::new);
                } catch (Throwable e) {
                    throw new IllegalStateException("Failed to register NeoForge BlockEntityRenderers", e);
                }
            });
        } catch (ClassNotFoundException ignored) {
            modBus.addListener(RegisterEvent.class, event -> {
                if (event.getRegistryKey().identifier().equals(Identifier.withDefaultNamespace("block_entity_renderer"))) {
                    Identifier vaneId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(WeatheredBlockEntities.WEATHER_VANE.get());
                    Identifier chimesId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(WeatheredBlockEntities.WIND_CHIMES.get());
                    if (vaneId != null) {
                        event.register((ResourceKey) event.getRegistryKey(), vaneId, () -> (BlockEntityRendererProvider) WeatherVaneRenderer::new);
                    }
                    if (chimesId != null) {
                        event.register((ResourceKey) event.getRegistryKey(), chimesId, () -> (BlockEntityRendererProvider) WindChimesRenderer::new);
                    }
                }
            });
        }
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        ClientWeatherState.init();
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
